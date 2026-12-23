package org.fuin.provewalk.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.fuin.provewalk.core.Bindings;
import org.fuin.provewalk.core.Context;
import org.fuin.provewalk.core.Entry;
import org.fuin.provewalk.core.Module;
import org.fuin.provewalk.core.ModuleCatalog;
import org.fuin.provewalk.core.Outcome;
import org.fuin.provewalk.core.Project;
import org.fuin.provewalk.core.Step;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

    @Step("the answer is {number}")
    static final class Answer implements Module {

        @Override
        public Entry entry(Context context) {
            return Entry.none();
        }

        @Override
        public void act(Context context) {
            // Only the outcome matters.
        }

        @Override
        public Outcome outcome(Context context) {
            return Outcome.lasting("the number is 42", () -> context.value("number").equals("42"));
        }
    }

    private static final Project PROJECT = new Project() {
        @Override
        public ModuleCatalog modules() {
            return ModuleCatalog.of(new Answer());
        }

        @Override
        public Bindings bindings() {
            return Bindings.builder().build();
        }
    };

    @TempDir
    private Path directory;

    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    @Test
    void checkDoesNotRun() throws Exception {
        assertThat(execute("check", journey("the answer is 42"))).isEqualTo(Main.OK);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("journey is valid: 1 variant");
        assertThat(directory.resolve("runs")).doesNotExist();
    }

    @Test
    void runReportsPassAndStop() throws Exception {
        assertThat(execute("run", journey("the answer is 42"))).isEqualTo(Main.OK);
        assertThat(execute("run", journey("the answer is 7"))).isEqualTo(Main.STOPPED);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains(
                "passed  the answer is 42", "PASSED, saved in",
                "STOPPED the answer is 7", "during outcome: the number is 42: does not hold");
    }

    @Test
    void resumesAndCleansUpByTheNameOfTheRun() throws Exception {
        final String journey = journey("the answer is 7");
        assertThat(execute("run", journey)).isEqualTo(Main.STOPPED);
        final String run;
        try (var runs = Files.list(directory.resolve("runs"))) {
            run = runs.findFirst().orElseThrow().getFileName().toString();
        }

        assertThat(execute("resume", run)).isEqualTo(Main.STOPPED);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("STOPPED after a resume, which is not a clean run");
        assertThat(execute("clean", run)).isEqualTo(Main.OK);
        assertThat(execute("resume", run)).isEqualTo(Main.REFUSED);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("CLEANED and cannot be resumed");
    }

    @Test
    void refusesARunThatDoesNotExist() throws Exception {
        assertThat(execute("resume", "missing")).isEqualTo(Main.REFUSED);
        assertThat(execute("clean", "../runs")).isEqualTo(Main.REFUSED);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("No such run: missing", "No such run: ../runs");
    }

    @Test
    void refusesWithoutActing() throws Exception {
        assertThat(execute("run", journey("nonsense"))).isEqualTo(Main.REFUSED);
        assertThat(execute("run", "missing.feature")).isEqualTo(Main.REFUSED);
        assertThat(execute("present", journey("the answer is 42"))).isEqualTo(Main.REFUSED);
        assertThat(execute("jump", "x")).isEqualTo(Main.REFUSED);
        assertThat(execute()).isEqualTo(Main.REFUSED);
        assertThat(new Main(new PrintStream(output), directory, List.of()).execute("run", "x"))
                .isEqualTo(Main.REFUSED);
        assertThat(directory.resolve("runs")).doesNotExist();
    }

    private String journey(String step) throws IOException {
        return Files.writeString(directory.resolve("journey.feature"),
                "Feature: F\n  Scenario: S\n    Then " + step + "\n").toString();
    }

    private int execute(String... args) throws IOException {
        return new Main(new PrintStream(output, true, StandardCharsets.UTF_8), directory.resolve("runs"),
                List.of(PROJECT)).execute(args);
    }
}
