package org.fuin.provewalk.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExplanationsTest {

    private static final String CREATE = "the author creates the document";

    private static final String APPROVE = "the approver approves the document on <surface>";

    private static final String WAIT = "the archive job finishes";

    @TempDir
    private Path directory;

    @BeforeEach
    void createJourney() throws IOException {
        Files.createFile(directory.resolve("j.feature"));
    }

    @Test
    void acceptsAFileThatRepeatsEverySentence() throws Exception {
        write("j.explain.en.yaml", file(shown(CREATE), shown(APPROVE), hidden(WAIT)));
        write("j.explain.de.yaml", file(hidden(CREATE), shown(APPROVE), shown(WAIT)));

        assertThat(Explanations.check(journey(CREATE, APPROVE, WAIT))).as("both languages").containsExactly("de", "en");
    }

    @Test
    void pictureBeforeAStepIsExplainedCompletelyOrNotAtAll() throws Exception {
        write("j.explain.en.yaml", file(shown(CREATE) + "    before:\n      bubble: Look\n      speech: Look here.\n"));
        assertThat(Explanations.check(journey(CREATE))).as("complete").containsExactly("en");

        write("j.explain.en.yaml", file(shown(CREATE) + "    before:\n      bubble: Look\n"));
        assertThat(problems(CREATE)).as("speech is missing").contains("step 1: it needs a bubble and speech");
    }

    @Test
    void pictureOfAFileIsShownOnlyIfItIsThere() throws Exception {
        write("j.explain.en.yaml", file(shown(CREATE)
                + "    before:\n      bubble: Look\n      speech: Look here.\n      picture: sizes.png\n"));
        assertThat(problems(CREATE)).as("nobody has made it").contains("step 1: there is no picture sizes.png");

        write("sizes.png", "");
        assertThat(Explanations.read(journey(CREATE), "en").parts()).as("what is told before the step, and the step")
                .extracting(Explanation.Part::picture).containsExactly(directory.resolve("sizes.png").toAbsolutePath(), null);
    }

    @Test
    void typingIsNeverSlowerThanRecorded() throws Exception {
        write("j.explain.en.yaml", file(shown(CREATE) + "    typing: 2.5\n"));
        assertThat(Explanations.check(journey(CREATE))).as("faster").containsExactly("en");

        write("j.explain.en.yaml", file(shown(CREATE) + "    typing: 0.5\n"));
        assertThat(problems(CREATE)).as("slower").contains("step 1: typing must be at least 1");
    }

    @Test
    void explanationMayBeginWithTheScreenOfItsStep() throws Exception {
        write("j.explain.en.yaml", file(shown(CREATE) + "    switched: true\n"));
        assertThat(Explanations.read(journey(CREATE), "en").parts()).as("with the screen")
                .extracting(Explanation.Part::switched).containsExactly(true);

        write("j.explain.en.yaml", file(shown(CREATE)));
        assertThat(Explanations.read(journey(CREATE), "en").parts()).as("with the step")
                .extracting(Explanation.Part::switched).containsExactly(false);
    }

    @Test
    void journeyNeedsNoExplanation() throws Exception {
        assertThat(Explanations.check(journey(CREATE))).as("languages").isEmpty();
    }

    @Test
    void showsAChangedSentenceBesideTheOldOne() throws Exception {
        write("j.explain.en.yaml", file(shown(CREATE), shown("the approver approves the document"), shown(WAIT)));

        assertThat(problems(CREATE, APPROVE, WAIT)).as("both sentences and what to do").isEqualTo("""
                j.explain.en.yaml, step 2 no longer matches the journey:
                  journey: the approver approves the document on <surface>
                  file:    the approver approves the document
                  Check whether the explanation is still right, and then take over the sentence.""");
    }

    @Test
    void newSentenceDoesNotShiftTheOthers() throws Exception {
        write("j.explain.en.yaml", file(shown(APPROVE), shown(WAIT)));

        assertThat(problems(CREATE, APPROVE, WAIT)).as("only the new sentence").isEqualTo(
                "j.explain.en.yaml, sentence 1 of the journey is not explained: \"" + CREATE
                        + "\"; explain it or add it with \"hidden: true\"");
    }

    @Test
    void noticesARemovedAndAMovedSentence() throws Exception {
        write("j.explain.en.yaml", file(shown(CREATE), shown("somebody else sings"), shown(WAIT), shown(APPROVE)));

        assertThat(problems(CREATE, APPROVE, WAIT)).as("both").contains(
                "step 2 is not in the journey: \"somebody else sings\"", "is in the wrong place").hasLineCount(2);
    }

    @Test
    void sameSentenceTwiceIsToldApartByTheOrder() throws Exception {
        write("j.explain.en.yaml", file(shown(CREATE), shown(APPROVE)));

        assertThat(problems(CREATE, APPROVE, CREATE)).as("the second one is missing")
                .contains("sentence 3 of the journey");
    }

    @Test
    void refusesAFileThatIsIncompleteOrMisspelled() throws Exception {
        write("j.explain.en.yaml", file("  - step: " + CREATE + "\n    bubble: Only this\n"));
        assertThat(problems(CREATE)).as("speech is missing").contains("step 1: it needs a bubble and speech");

        write("j.explain.en.yaml", file("  - step: " + CREATE + "\n    buble: Typo\n    speech: Text\n"));
        assertThat(problems(CREATE)).as("an unknown field").contains("buble");

        write("j.explain.en.yaml", "journey: other\nsteps:\n" + shown(CREATE));
        assertThat(problems(CREATE)).as("the head of the file").contains("journey other instead of j", "no title");

        write("j.explain.en.yaml", "");
        assertThat(problems(CREATE)).as("an empty file").contains("j.explain.en.yaml");
    }

    @Test
    void noticesFilesThatNoJourneyWouldFind() throws Exception {
        write("j.explain.yml", file(shown(CREATE)));
        write("renamed.explain.en.yaml", file(shown(CREATE)));

        assertThat(problems(CREATE)).as("both files").contains(
                "j.explain.yml: the name must be", "renamed.explain.en.yaml: there is no journey renamed.feature");
    }

    private String problems(String... sentences) {
        final InvalidExplanationException ex = catchThrowableOfType(InvalidExplanationException.class,
                () -> Explanations.check(journey(sentences)));
        assertThat(ex).as("the explanations are refused").isNotNull();
        return String.valueOf(ex.getMessage());
    }

    private Journey journey(String... sentences) {
        return new Journey("j", directory.resolve("j.feature"), "J", List.of(sentences), List.of());
    }

    private void write(String name, String content) throws IOException {
        Files.writeString(directory.resolve(name), content);
    }

    private static String file(String... steps) {
        return "journey: j\ntitle: A title\nsteps:\n" + String.join("", steps);
    }

    private static String shown(String sentence) {
        return "  - step: " + sentence + "\n    bubble: Short\n    speech: >\n      Longer.\n";
    }

    private static String hidden(String sentence) {
        return "  - step: " + sentence + "\n    hidden: true\n";
    }
}
