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

        assertThat(journey.id()).isEqualTo("approve-document");
        assertThat(journey.name()).isEqualTo("Approve a document");
        assertThat(journey.variants()).extracting(Variant::values)
                .containsExactly(Map.of("surface", "web"), Map.of("surface", "desktop"));
        final List<Call> calls = journey.variants().get(1).calls();
        assertThat(calls).extracting(Call::moduleId)
                .containsExactly("create-document", "approve-document", "archive-job-finishes");
        assertThat(calls.get(1).values())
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

        assertThat(journey.variants()).hasSize(1);
        assertThat(journey.variants().get(0).values()).isEmpty();
        assertThat(journey.variants().get(0).calls()).extracting(c -> c.values().get("document"))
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
                """)).containsExactly(
                "line 3: No module for \"author creates documnt \"report\"\"",
                "line 5: The examples table has no column for a placeholder in \"approver approves \"<document>\" on web\"",
                "line 4: Surface \"phone\" is not supported by \"approver approves \"report\" on phone\"; "
                        + "supported: [desktop, web]");
    }

    @Test
    void refusesWhatItWouldOtherwiseIgnore() {
        assertThat(problems("")).singleElement().asString().contains("no feature");
        assertThat(problems("Feature: F\n")).singleElement().asString().contains("no scenario");
        assertThat(problems("Feature: F\n  Scenario: S\n")).singleElement().asString().contains("no steps");
        assertThat(problems("""
                Feature: F
                  Scenario Outline: S
                    Given author creates document "<d>"
                    Examples:
                      | d |
                """)).singleElement().asString().contains("no rows");
        assertThat(problems("""
                Feature: F
                  Scenario: S
                    Given author creates document "a"
                  Scenario: T
                    Given author creates document "b"
                """)).singleElement().asString().startsWith("line 4: A journey has only one scenario");
        assertThat(problems("""
                Feature: F
                  Scenario: S
                    Given author creates document "a"
                      | x |
                """)).singleElement().asString().startsWith("line 3: Tables and texts");
        assertThat(problems("Feature: F\n  Scenario: S\n    Given x\n    nonsense\n"))
                .singleElement().asString().startsWith("line 4: ");
    }

    private List<String> problems(String text) {
        final InvalidJourneyException ex =
                catchThrowableOfType(InvalidJourneyException.class, () -> sample.read(directory, text));
        assertThat(ex).isNotNull();
        return ex.problems().stream().map(Problem::toString).toList();
    }
}
