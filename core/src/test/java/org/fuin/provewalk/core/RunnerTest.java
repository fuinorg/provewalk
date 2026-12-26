package org.fuin.provewalk.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RunnerTest {

    private static final String ONE_VARIANT = """
            Feature: F
              Scenario: S
                Given author creates document "report"
                When approver approves "report" on web
                Then the archive job finishes for "report"
            """;

    @TempDir
    private Path directory;

    private final Sample sample = new Sample();

    @Test
    void passesAndSavesResults() throws Exception {
        final RunResult result = run(ONE_VARIANT).get(0);

        assertThat(result.status()).as("every outcome was reached").isEqualTo(RunStatus.PASSED);
        assertThat(result.passed()).as("modules in the order of the journey").extracting(p -> p.call().moduleId())
                .containsExactly("create-document", "approve-document", "archive-job-finishes");
        assertThat(result.passed().get(2).duration()).as("waiting counts as part of the module")
                .isEqualTo(Duration.ofSeconds(2));
        assertThat(sample.actions).as("what the product was told").containsExactly("create", "approve on web");
        final Checkpoint checkpoint = result.files().readCheckpoint();
        assertThat(checkpoint.status()).as("the saved state").isEqualTo(RunStatus.PASSED);
        assertThat(checkpoint.run()).as("a name that tells the variant")
                .isEqualTo(result.run()).contains("-approve-document");
        assertThat(checkpoint.completed().get(0)).as("the first module with its result")
                .isEqualTo(new Checkpoint.Completed("create-document",
                "author creates document \"report\"", Map.of("document", "D-17")));
        assertThat(checkpoint.current()).as("nothing is running").isNull();
        assertThat(checkpoint.stopped()).as("nothing has stopped").isNull();
    }

    @Test
    void writesTimelineIncludingWhatTheSurfaceDid() throws Exception {
        final RunResult result = run(ONE_VARIANT).get(0);

        final List<JsonNode> events = new ArrayList<>();
        for (final String line : Files.readAllLines(result.files().timeline())) {
            events.add(RunFiles.JSON.readTree(line));
        }
        assertThat(events).as("every phase, and what the surface did in between")
                .extracting(e -> e.get("module").asText() + " " + e.get("event").asText())
                .containsExactly(
                        "create-document entry", "create-document action", "create-document outcome",
                        "create-document passed",
                        "approve-document entry", "approve-document action", "approve-document click",
                        "approve-document outcome", "approve-document passed",
                        "archive-job-finishes entry", "archive-job-finishes action", "archive-job-finishes outcome",
                        "archive-job-finishes passed");
        assertThat(events.get(6).at("/target/x").asInt()).as("where the surface clicked").isEqualTo(96);
        assertThat(events.get(12).get("at").asDouble()).as("seconds since the start").isEqualTo(2.0);
    }

    @Test
    void savesTheLastTextOfTheTerminalOnlyIfTheRunStops() throws Exception {
        // The cut goes through a character of two halves.
        sample.terminal = "\uD83D\uDE00" + "x".repeat(JsonTimeline.LONGEST_TERMINAL - 11) + "the reason";
        assertThat(run(ONE_VARIANT).get(0).files().terminal()).as("a run that passed").doesNotExist();

        sample.store.clear();
        sample.approvalIsLost = true;
        final RunResult stopped = run(ONE_VARIANT).get(0);

        assertThat(stopped.files().terminal()).as("the end of the last text, and whose it is").content()
                .startsWith("Module approve-document\n").endsWith("xthe reason")
                .hasSizeLessThan(JsonTimeline.LONGEST_TERMINAL + 100);
    }

    @Test
    void aTerminalThatCannotBeReadDoesNotChangeTheResult() throws Exception {
        sample.approvalIsLost = true;
        sample.unreadable = true;

        final RunResult stopped = run(ONE_VARIANT).get(0);

        assertStop(stopped, "approve-document", Phase.OUTCOME, "status: expected APPROVED but was WAITING");
        assertThat(stopped.files().timeline()).as("the timeline says why the text is missing").content()
                .contains("terminal-lost").contains("the terminal is gone");
    }

    @Test
    void missingEntryStopsBeforeTheAction() throws Exception {
        sample.store.put("report", "DRAFT");

        final RunResult result = run(ONE_VARIANT).get(0);

        assertStop(result, "create-document", Phase.ENTRY, "Entry is missing: status: expected none but was DRAFT");
        assertThat(sample.actions).as("the action needs its entry").isEmpty();
    }

    @Test
    void failedOutcomeStopsTheJourneyAndTheRemainingVariants() throws Exception {
        sample.approvalIsLost = true;

        final List<RunResult> results = run(Sample.JOURNEY);

        assertThat(results).as("a stop keeps the state for diagnosis").hasSize(1);
        assertStop(results.get(0), "approve-document", Phase.OUTCOME, "status: expected APPROVED but was WAITING");
        assertThat(results.get(0).files().readCheckpoint().completed()).as("only the module before the stop")
                .hasSize(1);
        assertThat(sample.actions).as("the later module did not act").containsExactly("create", "approve on web");
    }

    @Test
    void waitsUntilTheLimitAndReportsProgress() throws Exception {
        sample.archiveAfter = null;
        final List<Duration> progress = new ArrayList<>();

        final RunResult result = run(ONE_VARIANT, new RunListener() {
            @Override
            public void moduleWaiting(Call call, String reason, Duration elapsed) {
                progress.add(elapsed);
            }
        }).get(0);

        assertStop(result, "archive-job-finishes", Phase.OUTCOME,
                "document is archived: does not hold (waited 180000 ms)");
        assertThat(progress).as("once a minute").containsExactly(Duration.ofMinutes(1), Duration.ofMinutes(2));
    }

    @Test
    void stateThatCannotBeReadStopsLongBeforeTheLimitWithItsCause() throws Exception {
        final IllegalStateException failure = new IllegalStateException("disk full");
        final List<String> readings = new ArrayList<>();

        final RunResult result = play(Entry.none(), Outcome.lasting("file is there", () -> {
            readings.add("reading");
            throw failure;
        }).within(Duration.ofMinutes(10)));

        assertThat(readings).as("a few attempts, not ten minutes of them").hasSize(10);
        assertThat(result.stop().orElseThrow().cause()).as("the original failure").contains(failure);
        assertThat(result.stop().orElseThrow().reason()).as("what could not be read, and why")
                .startsWith("file is there: could not be read: java.lang.IllegalStateException: disk full");
    }

    @Test
    void stateThatCanBeReadAgainIsWaitedFor() throws Exception {
        final List<String> readings = new ArrayList<>();

        final RunResult result = play(Entry.none(), Outcome.lasting("file is there", () -> {
            readings.add("reading");
            // Fails for a moment, is read as missing, and fails for a moment again.
            if (readings.size() < 9 || readings.size() > 10 && readings.size() < 19) {
                throw new IllegalStateException("busy");
            }
            return readings.size() >= 19;
        }).within(Duration.ofMinutes(10)));

        assertThat(result.stop()).as("a short failure is no reason to stop").isEmpty();
    }

    @Test
    void entryThatCannotBeReadKeepsItsCause() throws Exception {
        final IllegalStateException failure = new IllegalStateException("disk full");

        final RunResult result = play(Entry.require("file is there", () -> {
            throw failure;
        }), Outcome.lasting("always", () -> true));

        assertThat(result.stop().orElseThrow().cause()).as("the original failure").contains(failure);
        assertStop(result, "act", Phase.ENTRY,
                "Entry is missing: file is there: could not be read: java.lang.IllegalStateException: disk full");
    }

    @Test
    void exceptionInTheActionStopsWithItsCauseAndKeepsResults() throws Exception {
        final IllegalStateException failure = new IllegalStateException("disk full");

        final RunResult result = play(context -> {
            context.saveResult("id", "7");
            throw failure;
        });

        assertThat(result.stop().orElseThrow().cause()).as("the original failure").contains(failure);
        assertStop(result, "act", Phase.ACTION, "java.lang.IllegalStateException: disk full");
        assertThat(result.files().readCheckpoint().stopped().results()).as("what was saved before the failure")
                .containsEntry("id", "7");
    }

    @Test
    void crashLeavesThePhaseAndResultsInTheCheckpoint() throws Exception {
        assertThatThrownBy(() -> play(context -> {
            context.saveResult("id", "7");
            throw new OutOfMemoryError("simulated");
        })).as("a crash is not a stop").isInstanceOf(OutOfMemoryError.class);

        final Path run;
        try (var runs = Files.list(directory.resolve("runs"))) {
            run = runs.findFirst().orElseThrow();
        }
        final Checkpoint checkpoint = new RunFiles(run).readCheckpoint();
        assertThat(checkpoint.status()).as("nobody could mark it as stopped").isEqualTo(RunStatus.RUNNING);
        assertThat(checkpoint.current()).as("the phase shows that it may have acted")
                .isEqualTo(new Checkpoint.Current("act", "acts", Phase.ACTION, Map.of("id", "7")));
    }

    @Test
    void interruptionIsRecordedAndPassedOn() throws Exception {
        final RunResult result;
        final boolean interrupted;
        try {
            result = play(context -> {
                throw new InterruptedException();
            });
        } finally {
            interrupted = Thread.interrupted();
        }

        assertThat(interrupted).as("the caller learns of the interruption").isTrue();
        assertStop(result, "act", Phase.ACTION, "The run was interrupted");
    }

    @Test
    void resultNameBelongsToOneModule() throws Exception {
        final Call call = call(context -> context.saveResult("id", "7"));
        final Variant variant = new Variant(Map.of(), List.of(call, call));

        final RunResult result = sample.runner(directory, RunListener.NONE)
                .run(new Journey("j", Path.of("j.feature"), "J", List.of(), List.of(variant)), variant);

        assertThat(result.passed()).as("only the first module passed").hasSize(1);
        assertThat(result.stop().orElseThrow().reason()).as("why the second one stopped")
                .contains("already saved the result \"id\"");
    }

    @FunctionalInterface
    private interface Action {
        void act(Context context) throws Exception;
    }

    private RunResult play(Action action) throws Exception {
        return play(call(action));
    }

    private RunResult play(Entry entry, Outcome outcome) throws Exception {
        return play(call(entry, context -> { }, outcome));
    }

    private RunResult play(Call call) throws Exception {
        final Variant variant = new Variant(Map.of(), List.of(call));
        return sample.runner(directory, RunListener.NONE)
                .run(new Journey("j", Path.of("j.feature"), "J", List.of(), List.of(variant)), variant);
    }

    private static Call call(Action action) {
        return call(Entry.none(), action, Outcome.lasting("always", () -> true));
    }

    private static Call call(Entry entry, Action action, Outcome outcome) {
        final Module module = new Module() {
            @Override
            public Entry entry(Context context) {
                return entry;
            }

            @Override
            public void act(Context context) throws Exception {
                action.act(context);
            }

            @Override
            public Outcome outcome(Context context) {
                return outcome;
            }
        };
        return new Call("act", module, Void.class, "acts", Map.of());
    }

    private List<RunResult> run(String text) throws Exception {
        return run(text, RunListener.NONE);
    }

    private List<RunResult> run(String text, RunListener listener) throws Exception {
        return sample.runner(directory, listener).run(sample.read(directory, text));
    }

    private static void assertStop(RunResult result, String module, Phase phase, String reason) throws Exception {
        assertThat(result.status()).as("the result").isEqualTo(RunStatus.STOPPED);
        final RunResult.Stop stop = result.stop().orElseThrow();
        assertThat(stop.call().moduleId()).as("where it stopped").isEqualTo(module);
        assertThat(stop.phase()).as("in which phase it stopped").isEqualTo(phase);
        assertThat(stop.reason()).as("why it stopped").isEqualTo(reason);
        final Checkpoint checkpoint = result.files().readCheckpoint();
        assertThat(checkpoint.status()).as("the saved state").isEqualTo(RunStatus.STOPPED);
        assertThat(checkpoint.stopped()).as("the saved stop").isNotNull();
        assertThat(checkpoint.stopped().phase()).as("the saved phase").isEqualTo(phase);
        assertThat(checkpoint.stopped().reason()).as("the saved reason").isEqualTo(reason);
    }
}
