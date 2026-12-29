package org.fuin.provewalk.core;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Reads and checks the files that explain a journey to a viewer, one per language, such as {@code install.explain.en.yaml} beside
 * {@code install.feature}. They repeat the sentences of the journey in the same order, so that a changed sentence makes
 * somebody look at its explanation.
 */
public final class Explanations {

    /** Content of a file. */
    private record Content(@Nullable String journey, @Nullable String title, @Nullable List<Explained> steps) {
    }

    /** What the viewer is told about a sentence, or that the sentence is hidden. */
    private record Explained(@Nullable String step, @Nullable Before before, @Nullable String bubble,
            @Nullable String speech, @Nullable String zoom, @Nullable Double typing, boolean switched,
            boolean hidden) {

        private boolean complete() {
            return hidden
                    ? before == null && bubble == null && speech == null && zoom == null && typing == null && !switched
                    : hasText(bubble) && hasText(speech) && (before == null || before.complete());
        }
    }

    /** At least the recorded speed: slower typing would only leave the viewer waiting. */
    private static boolean validTyping(Explained step) {
        return step.typing() == null || step.typing() >= 1;
    }

    /** What the viewer is told before the step begins, about the picture as it is or about one from a file. */
    private record Before(@Nullable String bubble, @Nullable String speech, @Nullable String picture) {

        private boolean complete() {
            return hasText(bubble) && hasText(speech);
        }
    }

    private static final Pattern FILE = Pattern.compile("(.+)\\.explain\\.([a-z]{2})\\.yaml");

    private static final Pattern MEANT_AS_FILE = Pattern.compile("(.+?)\\.explain\\b.*");

    private static final ObjectMapper YAML = new ObjectMapper(
            YAMLFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build());

    private Explanations() {
    }

    /**
     * Checks all explanations of a journey. A journey may have none.
     *
     * @return The languages in which it is explained, in alphabetical order.
     * @throws InvalidExplanationException A file does not fit the journey. The exception lists all problems.
     */
    public static List<String> check(Journey journey) throws IOException, InvalidExplanationException {
        final List<String> languages = new ArrayList<>();
        final List<String> problems = new ArrayList<>();
        for (final Path file : files(journey.file().toAbsolutePath())) {
            final String name = String.valueOf(file.getFileName());
            final Matcher meant = MEANT_AS_FILE.matcher(name);
            if (!meant.matches()) {
                continue;
            }
            final Matcher valid = FILE.matcher(name);
            if (!valid.matches()) {
                problems.add(name + ": the name must be <journey>.explain.<language>.yaml"
                        + " with two letters for the language");
            } else if (valid.group(1).equals(journey.id())) {
                languages.add(valid.group(2));
                problems.addAll(problems(name, file, journey));
            } else if (Files.notExists(file.resolveSibling(valid.group(1) + ".feature"))) {
                problems.add(name + ": there is no journey " + valid.group(1) + ".feature");
            }
        }
        if (!problems.isEmpty()) {
            throw new InvalidExplanationException(problems);
        }
        return List.copyOf(languages);
    }

    /**
     * Reads the explanation of a journey in one of the languages that {@link #check} has found.
     *
     * @throws InvalidExplanationException It does not fit the journey, or it hides a step, which no video supports yet.
     */
    public static Explanation read(Journey journey, String language) throws IOException, InvalidExplanationException {
        final Path file = journey.file().toAbsolutePath()
                .resolveSibling(journey.id() + ".explain." + language + ".yaml");
        final String name = String.valueOf(file.getFileName());
        final List<String> problems = problems(name, file, journey);
        if (!problems.isEmpty()) {
            throw new InvalidExplanationException(problems);
        }
        final Content content = YAML.readValue(Files.readString(file), Content.class);
        final List<Explained> steps = content.steps() == null ? List.of() : content.steps();
        final List<Explanation.Part> parts = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            final Explained step = steps.get(i);
            if (step.hidden()) {
                throw new InvalidExplanationException(List.of(name + ", step " + (i + 1) + ": a video cannot hide a step yet"));
            }
            if (step.before() != null) {
                final String picture = step.before().picture();
                parts.add(new Explanation.Part(i + 1, true, text(step.before().bubble()), text(step.before().speech()), 1,
                        false, picture == null ? null : file.resolveSibling(picture)));
            }
            parts.add(new Explanation.Part(i + 1, false, text(step.bubble()), text(step.speech()),
                    step.typing() == null ? 1 : step.typing(), step.switched(), null));
        }
        return new Explanation(text(content.title()), steps.size(), parts);
    }

    private static String text(@Nullable String text) {
        return text == null ? "" : text.strip();
    }

    private static List<Path> files(Path journey) throws IOException {
        try (Stream<Path> files = Files.list(journey.resolveSibling("."))) {
            return files.map(Path::normalize).sorted().toList();
        }
    }

    private static List<String> problems(String name, Path file, Journey journey) throws IOException {
        final Content content;
        try {
            content = YAML.readValue(Files.readString(file), Content.class);
        } catch (JsonProcessingException ex) {
            return List.of(name + ": " + ex.getMessage());
        }
        final List<String> problems = new ArrayList<>();
        if (!journey.id().equals(content.journey())) {
            problems.add(name + ": it names the journey " + content.journey() + " instead of " + journey.id());
        }
        if (!hasText(content.title())) {
            problems.add(name + ": it has no title");
        }
        final List<Explained> steps = content.steps() == null ? List.of() : content.steps();
        for (int i = 0; i < steps.size(); i++) {
            if (!validTyping(steps.get(i))) {
                problems.add(name + ", step " + (i + 1) + ": typing must be at least 1, the recorded speed");
            }
            if (!steps.get(i).complete()) {
                problems.add(name + ", step " + (i + 1) + ": it needs a bubble and speech, or only \"hidden: true\"");
            }
            final Before before = steps.get(i).before();
            if (before != null && before.picture() != null && !Files.isRegularFile(file.resolveSibling(before.picture()))) {
                problems.add(name + ", step " + (i + 1) + ": there is no picture " + before.picture());
            }
        }
        final List<String> explained = steps.stream().map(step -> String.valueOf(step.step())).toList();
        SentenceComparison.differences(journey.sentences(), explained)
                .forEach(difference -> problems.add(name + ", " + difference));
        return problems;
    }

    private static boolean hasText(@Nullable String text) {
        return text != null && !text.isBlank();
    }
}
