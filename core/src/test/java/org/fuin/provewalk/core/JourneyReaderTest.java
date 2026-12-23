package org.fuin.provewalk.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JourneyReaderTest {

    @TempDir
    private Path directory;

    private final Sample sample = new Sample();

    @Test
    void bindsEverySentenceOfEveryVariant() throws Exception {
        final Journey journey = sample.read(directory, Sample.JOURNEY);

        assertThat(journey.id()).as("the name of the file").isEqualTo("approve-document");
        assertThat(journey.sentences()).as("the sentences as written").hasSize(journey.variants().get(0).calls().size())
                .anyMatch(sentence -> sentence.contains("<surface>"));
        assertThat(journey.name()).as("the title in the file").isEqualTo("Approve a document");
        assertThat(journey.variants()).as("one variant per row of examples").extracting(Variant::values)
                .containsExactly(Map.of("surface", "web"), Map.of("surface", "desktop"));
        final List<Call> calls = journey.variants().get(1).calls();
        assertThat(calls).as("modules in the order of the sentences").extracting(Call::moduleId)
                .containsExactly("create-document", "approve-document", "archive-job-finishes");
        assertThat(calls.get(1).values()).as("values from the row and from the sentence")
                .isEqualTo(Map.of("identity", "approver", "document", "report", "surface", "desktop"));
    }

    @Test
    void readsBackgroundAndPlainScenario() throws Exception {
        final Journey journey = sample.read(directory, """
                Feature: F
                  Background:
                    Given author creates document "a <b> c"
                  Scenario: S
                    When approver approves "a <b> c" on web
                """);

        assertThat(journey.variants()).as("a plain scenario is one variant").hasSize(1);
        assertThat(journey.variants().get(0).values()).as("it has no example values").isEmpty();
        assertThat(journey.variants().get(0).calls()).as("the background comes first")
                .extracting(c -> c.values().get("document"))
                .containsExactly("a <b> c", "a <b> c");
    }

    @Test
    void reportsAllProblemsOnceWithTheirLines() {
        assertThat(problems("""
                Feature: F
                  Scenario Outline: S
                    Given author creates documnt "report"
                    When approver approves "report" on <surface>
                    And approver approves "<document>" on web
                    Examples:
                      | surface |
                      | web     |
                      | phone   |
                """)).as("every problem with its line").containsExactly(
                "line 3: No module for \"author creates documnt \"report\"\"",
                "line 5: The examples table has no column for a placeholder in \"approver approves \"<document>\" on web\"",
                "line 4: Surface \"phone\" is not supported by \"approver approves \"report\" on phone\"; "
                        + "supported: [desktop, web]");
    }

    @Test
    void refusesWhatItWouldOtherwiseIgnore() {
        assertThat(problems("")).as("an empty file").singleElement().asString().contains("no feature");
        assertThat(problems("Feature: F\n")).as("a feature that does nothing")
                .singleElement().asString().contains("no scenario");
        assertThat(problems("Feature: F\n  Scenario: S\n")).as("a scenario that does nothing")
                .singleElement().asString().contains("no steps");
        assertThat(problems("""
                Feature: F
                  Scenario Outline: S
                    Given author creates document "<d>"
                    Examples:
                      | d |
                """)).as("an outline without values").singleElement().asString().contains("no rows");
        assertThat(problems("""
                Feature: F
                  Scenario: S
                    Given author creates document "a"
                  Scenario: T
                    Given author creates document "b"
                """)).as("a second scenario")
                .singleElement().asString().startsWith("line 4: A journey has only one scenario");
        assertThat(problems("""
                Feature: F
                  Scenario: S
                    Given author creates document "a"
                      | x |
                """)).as("a table that no module reads")
                .singleElement().asString().startsWith("line 3: Tables and texts");
        assertThat(problems("Feature: F\n  Scenario: S\n    Given x\n    nonsense\n")).as("an unknown sentence")
                .singleElement().asString().startsWith("line 4: ");
    }

    private List<String> problems(String text) {
        final InvalidJourneyException ex =
                catchThrowableOfType(InvalidJourneyException.class, () -> sample.read(directory, text));
        assertThat(ex).as("the journey is refused").isNotNull();
        return ex.problems().stream().map(Problem::toString).toList();
    }
}
