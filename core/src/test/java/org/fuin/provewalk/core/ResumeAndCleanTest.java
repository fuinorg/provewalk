package org.fuin.provewalk.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Resumes and cleans up runs of modules that each create one thing in a small world. */
class ResumeAndCleanTest {

    @TempDir
    private Path directory;

    /** What exists. */
    private final Set<String> world = new TreeSet<>();

    /** What the modules did, in order. */
    private final List<String> actions = new ArrayList<>();

    private final List<String> removed = new ArrayList<>();

    private final Creates a = new Creates("a");

    private final Creates b = new Creates("b");

    private final Creates c = new Creates("c");

    @Test
    void continuesAtTheModuleWhoseEntryWasMissing() throws Exception {
        world.add("b");
        final RunResult stopped = run();
        assertThat(stopped.stop().orElseThrow().phase()).isEqualTo(Phase.ENTRY);

        world.remove("b");
        final RunResult result = resume(stopped);

        assertThat(result.status()).isEqualTo(RunStatus.PASSED);
        assertThat(result.resumed()).isTrue();
        assertThat(actions).containsExactly("a", "b", "c");
        assertThat(result.files().readCheckpoint().resumed()).isTrue();
        assertThat(result.files().readCheckpoint().completed()).extracting(Checkpoint.Completed::results)
                .containsExactly(Map.of("a", "made"), Map.of("b", "made"), Map.of("c", "made"));
        assertThat(Files.readString(result.files().timeline())).contains("\"stopped\"", "\"resumed\"");
    }

    @Test
    void doesNotActAgainWhenTheOutcomeWasReachedAfterTheStop() throws Exception {
        b.lost = true;
        final RunResult stopped = run();
        assertThat(stopped.stop().orElseThrow().phase()).isEqualTo(Phase.OUTCOME);

        world.add("b");
        assertThat(resume(stopped).status()).isEqualTo(RunStatus.PASSED);

        assertThat(actions).containsExactly("a", "b", "c");
    }

    @Test
    void doesNotActAgainAfterACrashInTheAction() throws Exception {
        b.crash = true;
        assertThatThrownBy(this::run).isInstanceOf(OutOfMemoryError.class);

        final RunResult result = runner().resume(journey(), onlyRun());

        assertThat(result.status()).isEqualTo(RunStatus.PASSED);
        assertThat(actions).containsExactly("a", "b", "c");
        assertThat(result.files().readCheckpoint().completed().get(1).results()).isEqualTo(Map.of("b", "made"));
    }

    @Test
    void asksForADecisionWhenActingAgainIsNotKnownToBeSafe() throws Exception {
        b.lost = true;
        final RunResult stopped = run();

        final RunResult again = resume(stopped);

        assertThat(again.stop().orElseThrow().reason()).contains("not known to be safe", "b exists: does not hold");
        assertThat(actions).containsExactly("a", "b");
        // Completing the action by hand is the decision.
        world.add("b");
        assertThat(resume(again).status()).isEqualTo(RunStatus.PASSED);
    }

    @Test
    void repeatableModuleActsAgainOnlyWhileItsEntryHolds() throws Exception {
        b.lost = true;
        b.repeatable = true;
        b.blocked = false;
        final RunResult stopped = run();

        b.blocked = true;
        final RunResult again = resume(stopped);
        assertThat(again.stop().orElseThrow().reason()).contains("cannot act again", "b is not blocked");
        assertThat(actions).containsExactly("a", "b");

        b.blocked = false;
        b.lost = false;
        assertThat(resume(again).status()).isEqualTo(RunStatus.PASSED);
        assertThat(actions).containsExactly("a", "b", "b", "c");
    }

    @Test
    void goesBackToTheModuleWhoseLastingOutcomeIsGone() throws Exception {
        c.lost = true;
        final RunResult stopped = run();

        world.remove("b");
        c.lost = false;
        final RunResult result = resume(stopped);

        assertThat(result.status()).isEqualTo(RunStatus.PASSED);
        assertThat(actions).containsExactly("a", "b", "c", "b", "c");
        assertThat(result.files().readCheckpoint().created()).extracting(Checkpoint.Resource::name)
                .containsExactly("a", "b", "c");
    }

    @Test
    void neverRebuildsTheEnvironment() throws Exception {
        a.kind = ModuleKind.ENVIRONMENT;
        c.lost = true;
        final RunResult stopped = run();
        final Checkpoint before = stopped.files().readCheckpoint();

        world.remove("a");

        assertThatThrownBy(() -> resume(stopped)).isInstanceOf(RunRefusedException.class)
                .hasMessageContaining("Restore it").hasMessageContaining("a exists: does not hold");
        assertThat(actions).containsExactly("a", "b", "c");
        assertThat(stopped.files().readCheckpoint()).isEqualTo(before);
    }

    @Test
    void refusesPassedChangedAndActiveRuns() throws Exception {
        final RunResult passed = run();
        assertThatThrownBy(() -> resume(passed)).isInstanceOf(RunRefusedException.class)
                .hasMessageContaining("PASSED");

        world.clear();
        c.lost = true;
        final RunResult stopped = run();
        final Journey changed = new Journey("j", Path.of("j.feature"), "J",
                List.of(new Variant(Map.of(), List.of(b.call(), a.call(), c.call()))));
        assertThatThrownBy(() -> runner().resume(changed, stopped.files())).isInstanceOf(RunRefusedException.class)
                .hasMessageContaining("journey has changed");

        try (FileChannel lock = stopped.files().lock()) {
            assertThatThrownBy(() -> resume(stopped)).isInstanceOf(RunRefusedException.class)
                    .hasMessageContaining("still active");
            assertThatThrownBy(() -> runner().clean(stopped.files())).isInstanceOf(RunRefusedException.class);
        }
        assertThat(world).containsExactly("a", "b");
    }

    @Test
    void refusesWhileAProcessOfTheRunIsAlive() throws Exception {
        c.lost = true;
        final RunResult stopped = run();
        final Process process = new ProcessBuilder("sleep", "60").start();
        try {
            try (JsonTimeline timeline = new JsonTimeline(stopped.files().timeline(), Ticker.SYSTEM)) {
                timeline.process(process.toHandle());
            }
            assertThatThrownBy(() -> resume(stopped)).isInstanceOf(RunRefusedException.class)
                    .hasMessageContaining("Process " + process.pid());
            assertThatThrownBy(() -> runner().clean(stopped.files())).isInstanceOf(RunRefusedException.class);
            assertThat(removed).isEmpty();
        } finally {
            process.destroyForcibly().waitFor();
        }

        runner().clean(stopped.files());
        assertThat(world).isEmpty();
    }

    @Test
    void removesWhatTheRunCreatedInReverseOrder() throws Exception {
        world.add("other");
        final RunResult result = run();

        runner().clean(result.files());

        assertThat(removed).containsExactly("c", "b", "a");
        assertThat(world).containsExactly("other");
        final Checkpoint checkpoint = result.files().readCheckpoint();
        assertThat(checkpoint.status()).isEqualTo(RunStatus.CLEANED);
        assertThat(checkpoint.created()).isEmpty();
        assertThatThrownBy(() -> resume(result)).isInstanceOf(RunRefusedException.class);
    }

    @Test
    void doesNotRemoveWhatTheRunFound() throws Exception {
        world.add("b");
        final RunResult stopped = run();

        runner().clean(stopped.files());

        assertThat(world).containsExactly("b");
    }

    @Test
    void keepsWhatCouldNotBeRemovedRegistered() throws Exception {
        final RunResult result = run();
        final Bindings broken = Bindings.builder().cleaner("thing", name -> {
            if (name.equals("b")) {
                throw new IllegalStateException("in use");
            }
        }).build();

        assertThatThrownBy(() -> new Runner(broken, directory, RunListener.NONE).clean(result.files()))
                .hasMessage("in use");

        assertThat(result.files().readCheckpoint().created()).extracting(Checkpoint.Resource::name)
                .containsExactly("a", "b");
        runner().clean(result.files());
        assertThat(removed).containsExactly("b", "a");
    }

    private RunResult run() throws Exception {
        final Journey journey = journey();
        return runner().run(journey, journey.variants().get(0));
    }

    private RunResult resume(RunResult result) throws Exception {
        return runner().resume(journey(), result.files());
    }

    private Runner runner() {
        final Bindings bindings = Bindings.builder().cleaner("thing", name -> {
            removed.add(name);
            world.remove(name);
        }).build();
        return new Runner(bindings, directory, RunListener.NONE);
    }

    private Journey journey() {
        return new Journey("j", Path.of("j.feature"), "J",
                List.of(new Variant(Map.of(), List.of(a.call(), b.call(), c.call()))));
    }

    private RunFiles onlyRun() throws Exception {
        try (var runs = Files.list(directory)) {
            return new RunFiles(runs.findFirst().orElseThrow());
        }
    }

    /** Creates the thing with its name. */
    private final class Creates implements Module {

        private final String name;

        private ModuleKind kind = ModuleKind.ACTION;

        /** The action has no effect. */
        private boolean lost;

        /** The runner dies right after the action. */
        private boolean crash;

        private boolean repeatable;

        private boolean blocked;

        private Creates(String name) {
            this.name = name;
        }

        Call call() {
            return new Call("creates", this, Void.class, "creates " + name, Map.of());
        }

        @Override
        public ModuleKind kind() {
            return kind;
        }

        @Override
        public boolean repeatable() {
            return repeatable;
        }

        @Override
        public Entry entry(Context context) {
            return Entry.require(name + " does not exist", () -> !world.contains(name))
                    .and(Condition.that(name + " is not blocked", () -> !blocked));
        }

        @Override
        public void act(Context context) {
            actions.add(name);
            context.creates("thing", name);
            if (!lost) {
                world.add(name);
            }
            context.saveResult(name, "made");
            if (crash) {
                throw new OutOfMemoryError("simulated");
            }
        }

        @Override
        public Outcome outcome(Context context) {
            return Outcome.lasting(name + " exists", () -> world.contains(name));
        }
    }
}
