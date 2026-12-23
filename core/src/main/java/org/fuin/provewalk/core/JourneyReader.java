package org.fuin.provewalk.core;

import io.cucumber.gherkin.GherkinParser;
import io.cucumber.messages.types.Envelope;
import io.cucumber.messages.types.Examples;
import io.cucumber.messages.types.Feature;
import io.cucumber.messages.types.FeatureChild;
import io.cucumber.messages.types.Location;
import io.cucumber.messages.types.Pickle;
import io.cucumber.messages.types.PickleStep;
import io.cucumber.messages.types.Scenario;
import io.cucumber.messages.types.TableRow;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Reads feature files and binds every sentence to a module. Nothing acts while a journey is read. */
public final class JourneyReader {

    private static final Pattern PLACEHOLDER = Pattern.compile("<[^<>\\s]+>");

    private static final String EXTENSION = ".feature";

    private final ModuleCatalog catalog;

    private final Bindings bindings;

    /** Creates a reader for the given modules and what is available to them. */
    public JourneyReader(ModuleCatalog catalog, Bindings bindings) {
        this.catalog = catalog;
        this.bindings = bindings;
    }

    /**
     * Reads and validates a journey completely.
     *
     * @throws InvalidJourneyException The journey cannot run. The exception lists all problems.
     */
    public Journey read(Path file) throws IOException, InvalidJourneyException {
        final Set<Problem> problems = new LinkedHashSet<>();
        final List<Pickle> pickles = new ArrayList<>();
        Optional<Feature> feature = Optional.empty();
        final GherkinParser parser = GherkinParser.builder().includeSource(false).build();
        for (final Envelope envelope : parser.parse(file).toList()) {
            envelope.getParseError().ifPresent(error -> problems.add(
                    new Problem(error.getSource().getLocation().map(Location::getLine).orElse(1), error.getMessage())));
            envelope.getPickle().ifPresent(pickles::add);
            if (envelope.getGherkinDocument().isPresent()) {
                feature = envelope.getGherkinDocument().get().getFeature();
            }
        }
        if (problems.isEmpty() && feature.isEmpty()) {
            problems.add(new Problem(1, "The file contains no feature"));
        }
        refuse(file, problems);

        final Feature content = feature.orElseThrow();
        final List<Scenario> scenarios = scenarios(content, problems);
        refuse(file, problems);

        final List<Variant> variants = variants(content, scenarios.get(0), pickles, problems);
        refuse(file, problems);

        final String fileName = String.valueOf(file.getFileName());
        final String id = fileName.endsWith(EXTENSION)
                ? fileName.substring(0, fileName.length() - EXTENSION.length())
                : fileName;
        return new Journey(id, file, content.getName(), sentences(content), variants);
    }

    private static void refuse(Path file, Set<Problem> problems) throws InvalidJourneyException {
        if (!problems.isEmpty()) {
            throw new InvalidJourneyException(file, List.copyOf(problems));
        }
    }

    private static List<Scenario> scenarios(Feature feature, Set<Problem> problems) {
        final List<Scenario> scenarios = new ArrayList<>();
        for (final FeatureChild child : feature.getChildren()) {
            child.getScenario().ifPresent(scenarios::add);
            child.getRule().ifPresent(rule -> problems.add(
                    new Problem(rule.getLocation().getLine(), "Rules are not supported")));
        }
        if (scenarios.isEmpty()) {
            problems.add(new Problem(feature.getLocation().getLine(), "The feature contains no scenario"));
        }
        scenarios.stream().skip(1).forEach(extra -> problems.add(new Problem(extra.getLocation().getLine(),
                "A journey has only one scenario; use an examples table for variants")));
        return scenarios;
    }

    private List<Variant> variants(Feature feature, Scenario scenario, List<Pickle> pickles, Set<Problem> problems) {
        final Map<String, Integer> lines = stepLines(feature);
        final Map<String, Map<String, String>> rows = exampleRows(scenario);
        final boolean outline = !scenario.getExamples().isEmpty();
        final List<Variant> variants = new ArrayList<>();
        for (final Pickle pickle : pickles) {
            final Map<String, String> values = pickle.getAstNodeIds().stream()
                    .filter(rows::containsKey).findFirst().map(rows::get).orElse(Map.of());
            final List<Call> calls = new ArrayList<>();
            for (final PickleStep step : pickle.getSteps()) {
                final int line = lines.getOrDefault(step.getAstNodeIds().get(0), scenario.getLocation().getLine());
                try {
                    calls.add(bind(step, outline));
                } catch (IllegalArgumentException ex) {
                    problems.add(new Problem(line, String.valueOf(ex.getMessage())));
                }
            }
            variants.add(new Variant(values, calls));
        }
        if (pickles.isEmpty() || pickles.stream().anyMatch(pickle -> pickle.getSteps().isEmpty())) {
            problems.add(new Problem(scenario.getLocation().getLine(), outline
                    ? "The scenario has no steps, or its examples table has no rows"
                    : "The scenario has no steps"));
        }
        return variants;
    }

    /** Binds a step to the only module that answers to it, or says why that is not possible. */
    private Call bind(PickleStep step, boolean outline) {
        final String text = step.getText();
        if (step.getArgument().isPresent()) {
            throw new IllegalArgumentException("Tables and texts below a step are not supported: \"" + text + "\"");
        }
        if (outline && PLACEHOLDER.matcher(text).find()) {
            throw new IllegalArgumentException(
                    "The examples table has no column for a placeholder in \"" + text + "\"");
        }
        final List<ModuleCatalog.Match> matches = catalog.find(text);
        if (matches.isEmpty()) {
            throw new IllegalArgumentException("No module for \"" + text + "\"");
        }
        if (matches.size() > 1) {
            throw new IllegalArgumentException("More than one module for \"" + text + "\": "
                    + matches.stream().map(m -> m.definition().id()).toList());
        }
        final ModuleCatalog.Definition definition = matches.get(0).definition();
        final Map<String, String> values = matches.get(0).values();
        final String surface = values.get(Step.SURFACE_PARAMETER);
        if (surface != null) {
            final Set<String> supported = bindings.surfaceNames(definition.surface());
            if (!supported.contains(surface)) {
                throw new IllegalArgumentException("Surface \"" + surface + "\" is not supported by \"" + text
                        + "\"; supported: " + supported);
            }
        }
        return new Call(definition.id(), definition.module(), definition.surface(), text, values);
    }

    private static List<String> sentences(Feature feature) {
        final List<String> sentences = new ArrayList<>();
        for (final FeatureChild child : feature.getChildren()) {
            child.getBackground().ifPresent(b -> b.getSteps().forEach(step -> sentences.add(step.getText())));
            child.getScenario().ifPresent(s -> s.getSteps().forEach(step -> sentences.add(step.getText())));
        }
        return sentences;
    }

    private static Map<String, Integer> stepLines(Feature feature) {
        final Map<String, Integer> lines = new HashMap<>();
        for (final FeatureChild child : feature.getChildren()) {
            child.getBackground().ifPresent(b -> b.getSteps()
                    .forEach(step -> lines.put(step.getId(), step.getLocation().getLine())));
            child.getScenario().ifPresent(s -> s.getSteps()
                    .forEach(step -> lines.put(step.getId(), step.getLocation().getLine())));
        }
        return lines;
    }

    private static Map<String, Map<String, String>> exampleRows(Scenario scenario) {
        final Map<String, Map<String, String>> rows = new HashMap<>();
        for (final Examples examples : scenario.getExamples()) {
            examples.getTableHeader().ifPresent(header -> {
                for (final TableRow row : examples.getTableBody()) {
                    final Map<String, String> values = new LinkedHashMap<>();
                    for (int i = 0; i < header.getCells().size(); i++) {
                        values.put(header.getCells().get(i).getValue(), row.getCells().get(i).getValue());
                    }
                    rows.put(row.getId(), values);
                }
            });
        }
        return rows;
    }
}
