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

        assertThat(result.status()).isEqualTo(RunStatus.PASSED);
        assertThat(result.passed()).extracting(p -> p.call().moduleId())
                .containsExactly("create-document", "approve-document", "archive-job-finishes");
        assertThat(result.passed().get(2).duration()).isEqualTo(Duration.ofSeconds(2));
        assertThat(sample.actions).containsExactly("create", "approve on web");
        final Checkpoint checkpoint = result.files().readCheckpoint();
        assertThat(checkpoint.status()).isEqualTo(RunStatus.PASSED);
        assertThat(checkpoint.run()).isEqualTo(result.run()).contains("-approve-document");
        assertThat(checkpoint.completed().get(0)).isEqualTo(new Checkpoint.Completed("create-document",
                "author creates document \"report\"", Map.of("document", "D-17")));
        assertThat(checkpoint.current()).isNull();
        assertThat(checkpoint.stopped()).isNull();
    }

    @Test
    void writesTimelineIncludingWhatTheSurfaceDid() throws Exception {
        final RunResult result = run(ONE_VARIANT).get(0);

        final List<JsonNode> events = new ArrayList<>();
        for (final String line : Files.readAllLines(result.files().timeline())) {
            events.add(RunFiles.JSON.readTree(line));
        }
        assertThat(events).extracting(e -> e.get("module").asText() + " " + e.get("event").asText())
                .containsExactly(
                        "create-document entry", "create-document action", "create-document outcome",
                        "create-document passed",
                        "approve-document entry", "approve-document action", "approve-document click",
                        "approve-document outcome", "approve-document passed",
                        "archive-job-finishes entry", "archive-job-finishes action", "archive-job-finishes outcome",
                        "archive-job-finishes passed");
        assertThat(events.get(6).at("/target/x").asInt()).isEqualTo(96);
        assertThat(events.get(12).get("at").asDouble()).isEqualTo(2.0);
    }

    @Test
    void missingEntryStopsBeforeTheAction() throws Exception {
        sample.store.put("report", "DRAFT");

        final RunResult result = run(ONE_VARIANT).get(0);

        assertStop(result, "create-document", Phase.ENTRY, "Entry is missing: status: expected none but was DRAFT");
        assertThat(sample.actions).isEmpty();
    }

    @Test
    void failedOutcomeStopsTheJourneyAndTheRemainingVariants() throws Exception {
        sample.approvalIsLost = true;

        final List<RunResult> results = run(Sample.JOURNEY);

        assertThat(results).hasSize(1);
        assertStop(results.get(0), "approve-document", Phase.OUTCOME, "status: expected APPROVED but was WAITING");
        assertThat(results.get(0).files().readCheckpoint().completed()).hasSize(1);
        assertThat(sample.actions).containsExactly("create", "approve on web");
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
        assertThat(progress).containsExactly(Duration.ofMinutes(1), Duration.ofMinutes(2));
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
        assertThat(result.stop().orElseThrow().reason())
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

        assertThat(result.stop().orElseThrow().cause()).contains(failure);
        assertStop(result, "act", Phase.ACTION, "java.lang.IllegalStateException: disk full");
        assertThat(result.files().readCheckpoint().stopped().results()).containsEntry("id", "7");
    }

    @Test
    void crashLeavesThePhaseAndResultsInTheCheckpoint() throws Exception {
        assertThatThrownBy(() -> play(context -> {
            context.saveResult("id", "7");
            throw new OutOfMemoryError("simulated");
        })).isInstanceOf(OutOfMemoryError.class);

        final Path run;
        try (var runs = Files.list(directory.resolve("runs"))) {
            run = runs.findFirst().orElseThrow();
        }
        final Checkpoint checkpoint = new RunFiles(run).readCheckpoint();
        assertThat(checkpoint.status()).isEqualTo(RunStatus.RUNNING);
        assertThat(checkpoint.current())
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

        assertThat(interrupted).isTrue();
        assertStop(result, "act", Phase.ACTION, "The run was interrupted");
    }

    @Test
    void resultNameBelongsToOneModule() throws Exception {
        final Call call = call(context -> context.saveResult("id", "7"));
        final Variant variant = new Variant(Map.of(), List.of(call, call));

        final RunResult result = sample.runner(directory, RunListener.NONE)
                .run(new Journey("j", Path.of("j.feature"), "J", List.of(variant)), variant);

        assertThat(result.passed()).hasSize(1);
        assertThat(result.stop().orElseThrow().reason()).contains("already saved the result \"id\"");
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
                .run(new Journey("j", Path.of("j.feature"), "J", List.of(variant)), variant);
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
        assertThat(result.status()).isEqualTo(RunStatus.STOPPED);
        final RunResult.Stop stop = result.stop().orElseThrow();
        assertThat(stop.call().moduleId()).isEqualTo(module);
        assertThat(stop.phase()).isEqualTo(phase);
        assertThat(stop.reason()).isEqualTo(reason);
        final Checkpoint checkpoint = result.files().readCheckpoint();
        assertThat(checkpoint.status()).isEqualTo(RunStatus.STOPPED);
        assertThat(checkpoint.stopped()).isNotNull();
        assertThat(checkpoint.stopped().phase()).isEqualTo(phase);
        assertThat(checkpoint.stopped().reason()).isEqualTo(reason);
    }
}
