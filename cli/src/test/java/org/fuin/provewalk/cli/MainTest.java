package org.fuin.provewalk.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.fuin.provewalk.core.Bindings;
import org.fuin.provewalk.core.Context;
import org.fuin.provewalk.core.Entry;
import org.fuin.provewalk.core.Module;
import org.fuin.provewalk.core.ModuleCatalog;
import org.fuin.provewalk.core.Outcome;
import org.fuin.provewalk.core.Presentation;
import org.fuin.provewalk.core.Project;
import org.fuin.provewalk.core.RecordingMark;
import org.fuin.provewalk.core.RunListener;
import org.fuin.provewalk.core.Step;
import org.fuin.provewalk.core.VideoMaker;
import org.fuin.provewalk.core.VideoRefusedException;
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

    private static final Project WITH_PRESENTATION = new Project() {
        @Override
        public ModuleCatalog modules() {
            return PROJECT.modules();
        }

        @Override
        public Bindings bindings() {
            return PROJECT.bindings();
        }

        @Override
        public Optional<Presentation> presentation() {
            return Optional.of(new Presentation(bindings(), new RunListener() { }));
        }
    };

    @TempDir
    private Path directory;

    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    private List<VideoMaker> videoMakers = List.of();

    @Test
    void checkDoesNotRun() throws Exception {
        assertThat(execute("check", journey("the answer is 42"))).as("a valid journey").isEqualTo(Main.OK);
        assertThat(output.toString(StandardCharsets.UTF_8)).as("the answer to a person")
                .contains("journey is valid: 1 variant");
        assertThat(directory.resolve("runs")).as("checking runs nothing").doesNotExist();
    }

    @Test
    void explanationThatDoesNotFitStopsCheckingAndPresentingButNotRunning() throws Exception {
        final String journey = journey("the answer is 42");
        Files.writeString(directory.resolve("journey.explain.en.yaml"), """
                journey: journey
                title: The answer
                steps:
                  - step: the answer is 41
                    bubble: The answer
                    speech: This is the answer.
                """);

        assertThat(execute("check", journey)).as("checking").isEqualTo(Main.REFUSED);
        assertThat(output.toString(StandardCharsets.UTF_8)).as("what a person reads")
                .contains("step 1 no longer matches the journey");
        assertThat(main(WITH_PRESENTATION).execute("present", journey)).as("presenting").isEqualTo(Main.REFUSED);
        assertThat(directory.resolve("runs")).as("nothing acted").doesNotExist();
        assertThat(execute("run", journey)).as("a test needs no explanation").isEqualTo(Main.OK);
    }

    @Test
    void presentingMarksTheStepsForARecording() throws Exception {
        assertThat(main(WITH_PRESENTATION).execute("present", journey("the answer is 42"))).as("presenting")
                .isEqualTo(Main.OK);

        assertThat(output.toString(StandardCharsets.UTF_8)).as("the step, and an end before the report")
                .containsSubsequence(RecordingMark.step(1), RecordingMark.END, "PASSED");
    }

    @Test
    void runReportsPassAndStop() throws Exception {
        assertThat(execute("run", journey("the answer is 42"))).as("a journey that passes").isEqualTo(Main.OK);
        assertThat(execute("run", journey("the answer is 7"))).as("a journey that stops").isEqualTo(Main.STOPPED);
        assertThat(output.toString(StandardCharsets.UTF_8)).as("what a person reads about both runs").contains(
                "passed  the answer is 42", "PASSED, saved in",
                "STOPPED the answer is 7", "during outcome: the number is 42: does not hold");
    }

    @Test
    void resumesAndCleansUpByTheNameOfTheRun() throws Exception {
        final String journey = journey("the answer is 7");
        assertThat(execute("run", journey)).as("the run that will be resumed").isEqualTo(Main.STOPPED);
        final String run;
        try (var runs = Files.list(directory.resolve("runs"))) {
            run = runs.findFirst().orElseThrow().getFileName().toString();
        }

        assertThat(execute("resume", run)).as("the cause was not fixed").isEqualTo(Main.STOPPED);
        assertThat(output.toString(StandardCharsets.UTF_8)).as("a resumed run is never called clean")
                .contains("STOPPED after a resume, which is not a clean run");
        assertThat(execute("clean", run)).as("cleaning up a stopped run").isEqualTo(Main.OK);
        assertThat(execute("resume", run)).as("nothing is left to resume").isEqualTo(Main.REFUSED);
        assertThat(output.toString(StandardCharsets.UTF_8)).as("why it is refused")
                .contains("CLEANED and cannot be resumed");
    }

    @Test
    void rendersARunAlsoWithTheJourneyOfThisComputer() throws Exception {
        final String journey = journey("the answer is 42");
        assertThat(execute("run", journey)).as("the run that is rendered").isEqualTo(Main.OK);
        final String run;
        try (var runs = Files.list(directory.resolve("runs"))) {
            run = runs.findFirst().orElseThrow().getFileName().toString();
        }
        assertThat(execute("render", run)).as("without the module that makes videos").isEqualTo(Main.REFUSED);

        final List<String> made = new ArrayList<>();
        videoMakers = List.of((found, files, progress) -> {
            made.add(files.run() + " " + found.file());
            return List.of();
        });
        assertThat(execute("render", run)).as("a run of this computer").isEqualTo(Main.OK);
        final Path moved = Files.move(Path.of(journey), Files.createDirectory(directory.resolve("moved")).resolve("journey.feature"));
        assertThat(execute("render", run)).as("the journey is no longer where it was").isEqualTo(Main.REFUSED);
        assertThat(execute("render", run, moved.toString())).as("with the journey as it lies here").isEqualTo(Main.OK);
        final Path other = Files.copy(moved, moved.resolveSibling("other.feature"));
        assertThat(execute("render", run, other.toString())).as("with another journey").isEqualTo(Main.REFUSED);
        assertThat(made).as("what was rendered").containsExactly(run + " " + journey, run + " " + moved);

        videoMakers = List.of((found, files, progress) -> {
            throw new VideoRefusedException("no recording");
        });
        assertThat(execute("render", run, moved.toString())).as("a refused video").isEqualTo(Main.REFUSED);
        assertThat(output.toString(StandardCharsets.UTF_8)).as("the reason").contains("no recording", "is a run of journey, not of other");
    }

    @Test
    void refusesARunThatDoesNotExist() throws Exception {
        assertThat(execute("resume", "missing")).as("a name without a run").isEqualTo(Main.REFUSED);
        assertThat(execute("clean", "../runs")).as("a path to somewhere else").isEqualTo(Main.REFUSED);
        assertThat(output.toString(StandardCharsets.UTF_8)).as("both names are repeated")
                .contains("No such run: missing", "No such run: ../runs");
    }

    @Test
    void refusesWithoutActing() throws Exception {
        assertThat(execute("run", journey("nonsense"))).as("a sentence without a module").isEqualTo(Main.REFUSED);
        assertThat(execute("run", "missing.feature")).as("a file that does not exist").isEqualTo(Main.REFUSED);
        assertThat(execute("present", journey("the answer is 42"))).as("a project without a presentation")
                .isEqualTo(Main.REFUSED);
        assertThat(execute("jump", "x")).as("an unknown subcommand").isEqualTo(Main.REFUSED);
        assertThat(execute()).as("no subcommand").isEqualTo(Main.REFUSED);
        assertThat(new Main(new PrintStream(output), directory, List.of(), List.of()).execute("run", "x")).as("a class path without a project")
                .isEqualTo(Main.REFUSED);
        assertThat(directory.resolve("runs")).as("none of these acted").doesNotExist();
    }

    private String journey(String step) throws IOException {
        return Files.writeString(directory.resolve("journey.feature"),
                "Feature: F\n  Scenario: S\n    Then " + step + "\n").toString();
    }

    private int execute(String... args) throws IOException {
        return main(PROJECT).execute(args);
    }

    private Main main(Project project) {
        return new Main(new PrintStream(output, true, StandardCharsets.UTF_8), directory.resolve("runs"),
                List.of(project), videoMakers);
    }
}
