package org.fuin.provewalk.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** All modules a journey can use, found by their sentences. */
public final class ModuleCatalog {

    private static final Pattern PARAMETER = Pattern.compile("\\{([^{}]*)}");

    /** A quoted text, or a single word. A word never contains an unresolved placeholder such as {@code <surface>}. */
    private static final String VALUE = "(?:\"([^\"]*)\"|([^\\s\"<>]+))";

    /** A module with its parsed sentence. */
    record Definition(String id, Module module, Class<?> surface, Pattern pattern,
            List<String> parameters) {
    }

    /** A module that answers to a step, and the values the step gives to its parameters. */
    record Match(Definition definition, Map<String, String> values) {
    }

    private final List<Definition> definitions;

    private ModuleCatalog(List<Definition> definitions) {
        this.definitions = List.copyOf(definitions);
    }

    /** Creates a catalog and refuses modules that break the contract. */
    public static ModuleCatalog of(Module... modules) {
        return of(List.of(modules));
    }

    /** Creates a catalog and refuses modules that break the contract. */
    public static ModuleCatalog of(Collection<? extends Module> modules) {
        final List<Definition> definitions = new ArrayList<>();
        final Set<String> ids = new HashSet<>();
        for (final Module module : modules) {
            final Definition definition = define(module);
            if (!ids.add(definition.id())) {
                throw new IllegalArgumentException("More than one module is named \"" + definition.id() + "\"");
            }
            definitions.add(definition);
        }
        return new ModuleCatalog(definitions);
    }

    private static Definition define(Module module) {
        final Class<?> type = module.getClass();
        final Step step = type.getAnnotation(Step.class);
        if (step == null) {
            throw new IllegalArgumentException(type.getName() + " has no @Step annotation");
        }
        final List<String> parameters = new ArrayList<>();
        final StringBuilder regex = new StringBuilder();
        final Matcher matcher = PARAMETER.matcher(step.value());
        int end = 0;
        while (matcher.find()) {
            final String name = matcher.group(1);
            if (name.isBlank() || parameters.contains(name)) {
                throw new IllegalArgumentException(
                        type.getName() + " has an empty or repeated parameter in \"" + step.value() + "\"");
            }
            parameters.add(name);
            regex.append(Pattern.quote(step.value().substring(end, matcher.start()))).append(VALUE);
            end = matcher.end();
        }
        regex.append(Pattern.quote(step.value().substring(end)));

        final boolean usesSurface = !step.surface().equals(Void.class);
        if (usesSurface != parameters.contains(Step.SURFACE_PARAMETER)) {
            throw new IllegalArgumentException(type.getName() + " must declare both a surface interface and the parameter {"
                    + Step.SURFACE_PARAMETER + "}, or neither");
        }
        return new Definition(idOf(type), module, step.surface(), Pattern.compile(regex.toString()),
                List.copyOf(parameters));
    }

    private static String idOf(Class<?> type) {
        final String name = type.getSimpleName();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("A module needs a named class: " + type.getName());
        }
        return name.replaceAll("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", "-").toLowerCase(Locale.ROOT);
    }

    /** Returns every module that answers to the sentence. A valid journey has exactly one per sentence. */
    List<Match> find(String sentence) {
        final List<Match> matches = new ArrayList<>();
        for (final Definition definition : definitions) {
            final Matcher matcher = definition.pattern().matcher(sentence);
            if (matcher.matches()) {
                final Map<String, String> values = new LinkedHashMap<>();
                for (int i = 0; i < definition.parameters().size(); i++) {
                    final String quoted = matcher.group(2 * i + 1);
                    values.put(definition.parameters().get(i), quoted != null ? quoted : matcher.group(2 * i + 2));
                }
                matches.add(new Match(definition, values));
            }
        }
        return matches;
    }
}
