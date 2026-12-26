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
        assertThat(stopped.stop().orElseThrow().phase()).as("stopped before anything happened").isEqualTo(Phase.ENTRY);

        Files.writeString(stopped.files().terminal(), "what the terminal showed");

        world.remove("b");
        final RunResult result = resume(stopped);

        assertThat(result.status()).as("the cause is gone").isEqualTo(RunStatus.PASSED);
        assertThat(result.files().terminal()).as("the text of a stop that is over").doesNotExist();
        assertThat(result.resumed()).as("not a clean run").isTrue();
        assertThat(actions).as("completed modules do not act again").containsExactly("a", "b", "c");
        assertThat(result.files().readCheckpoint().resumed()).as("the checkpoint knows it as well").isTrue();
        assertThat(result.files().readCheckpoint().completed()).as("results of the first run are kept")
                .extracting(Checkpoint.Completed::results)
                .containsExactly(Map.of("a", "made"), Map.of("b", "made"), Map.of("c", "made"));
        assertThat(Files.readString(result.files().timeline())).as("both parts are in one timeline")
                .contains("\"stopped\"", "\"resumed\"");
    }

    @Test
    void doesNotActAgainWhenTheOutcomeWasReachedAfterTheStop() throws Exception {
        b.lost = true;
        final RunResult stopped = run();
        assertThat(stopped.stop().orElseThrow().phase()).as("stopped after the action").isEqualTo(Phase.OUTCOME);

        world.add("b");
        assertThat(resume(stopped).status()).as("the outcome was reached meanwhile").isEqualTo(RunStatus.PASSED);

        assertThat(actions).as("the module that had acted does not act again").containsExactly("a", "b", "c");
    }

    @Test
    void doesNotActAgainAfterACrashInTheAction() throws Exception {
        b.crash = true;
        assertThatThrownBy(this::run).as("the crash itself").isInstanceOf(OutOfMemoryError.class);

        final RunResult result = runner().resume(journey(), onlyRun());

        assertThat(result.status()).as("the action had done its work before the crash").isEqualTo(RunStatus.PASSED);
        assertThat(actions).as("the module that had acted does not act again").containsExactly("a", "b", "c");
        assertThat(result.files().readCheckpoint().completed().get(1).results()).as("the result saved before the crash")
                .isEqualTo(Map.of("b", "made"));
    }

    @Test
    void asksForADecisionWhenActingAgainIsNotKnownToBeSafe() throws Exception {
        b.lost = true;
        final RunResult stopped = run();

        final RunResult again = resume(stopped);

        assertThat(again.stop().orElseThrow().reason()).as("why a person must decide")
                .contains("not known to be safe", "b exists: does not hold");
        assertThat(actions).as("it did not act again").containsExactly("a", "b");
        // Completing the action by hand is the decision.
        world.add("b");
        assertThat(resume(again).status()).as("the person has completed the action").isEqualTo(RunStatus.PASSED);
    }

    @Test
    void repeatableModuleActsAgainOnlyWhileItsEntryHolds() throws Exception {
        b.lost = true;
        b.repeatable = true;
        b.blocked = false;
        final RunResult stopped = run();

        b.blocked = true;
        final RunResult again = resume(stopped);
        assertThat(again.stop().orElseThrow().reason()).as("both reasons")
                .contains("cannot act again", "b is not blocked");
        assertThat(actions).as("it did not act again").containsExactly("a", "b");

        b.blocked = false;
        b.lost = false;
        assertThat(resume(again).status()).as("the entry holds again").isEqualTo(RunStatus.PASSED);
        assertThat(actions).as("only the repeatable module acted twice").containsExactly("a", "b", "b", "c");
    }

    @Test
    void goesBackToTheModuleWhoseLastingOutcomeIsGone() throws Exception {
        c.lost = true;
        final RunResult stopped = run();

        world.remove("b");
        c.lost = false;
        final RunResult result = resume(stopped);

        assertThat(result.status()).as("the lost state was made again").isEqualTo(RunStatus.PASSED);
        assertThat(actions).as("everything from the lost state on").containsExactly("a", "b", "c", "b", "c");
        assertThat(result.files().readCheckpoint().created()).as("nothing is registered twice")
                .extracting(Checkpoint.Resource::name)
                .containsExactly("a", "b", "c");
    }

    @Test
    void neverRebuildsTheEnvironment() throws Exception {
        a.kind = ModuleKind.ENVIRONMENT;
        c.lost = true;
        final RunResult stopped = run();
        final Checkpoint before = stopped.files().readCheckpoint();

        world.remove("a");

        assertThatThrownBy(() -> resume(stopped)).as("the environment is lost").isInstanceOf(RunRefusedException.class)
                .hasMessageContaining("Restore it").hasMessageContaining("a exists: does not hold");
        assertThat(actions).as("nothing acted after the refusal").containsExactly("a", "b", "c");
        assertThat(stopped.files().readCheckpoint()).as("the checkpoint is unchanged").isEqualTo(before);
    }

    @Test
    void refusesPassedChangedAndActiveRuns() throws Exception {
        final RunResult passed = run();
        assertThatThrownBy(() -> resume(passed)).as("a run that has passed").isInstanceOf(RunRefusedException.class)
                .hasMessageContaining("PASSED");

        world.clear();
        c.lost = true;
        final RunResult stopped = run();
        final Journey changed = new Journey("j", Path.of("j.feature"), "J",
                List.of(), List.of(new Variant(Map.of(), List.of(b.call(), a.call(), c.call()))));
        assertThatThrownBy(() -> runner().resume(changed, stopped.files())).as("a journey with another beginning")
                .isInstanceOf(RunRefusedException.class)
                .hasMessageContaining("journey has changed");

        try (FileChannel lock = stopped.files().lock()) {
            assertThatThrownBy(() -> resume(stopped)).as("a run that is in use").isInstanceOf(RunRefusedException.class)
                    .hasMessageContaining("still active");
            assertThatThrownBy(() -> runner().clean(stopped.files())).as("cleaning up a run that is in use")
                    .isInstanceOf(RunRefusedException.class);
        }
        assertThat(world).as("no refusal changed anything").containsExactly("a", "b");
    }

    @Test
    void refusesWhileAProcessOfTheRunIsAlive() throws Exception {
        c.lost = true;
        final RunResult stopped = run();
        final Process process = new ProcessBuilder("sleep", "60").start();
        try {
            try (JsonTimeline timeline = new JsonTimeline(stopped.files(), Ticker.SYSTEM)) {
                timeline.process(process.toHandle());
            }
            assertThatThrownBy(() -> resume(stopped)).as("a process may still change the state")
                    .isInstanceOf(RunRefusedException.class)
                    .hasMessageContaining("Process " + process.pid());
            assertThatThrownBy(() -> runner().clean(stopped.files()))
                    .as("a process may still use what would be removed")
                    .isInstanceOf(RunRefusedException.class);
            assertThat(removed).as("nothing was removed").isEmpty();
        } finally {
            process.destroyForcibly().waitFor();
        }

        runner().clean(stopped.files());
        assertThat(world).as("the process has ended").isEmpty();
    }

    @Test
    void removesWhatTheRunCreatedInReverseOrder() throws Exception {
        world.add("other");
        final RunResult result = run();

        runner().clean(result.files());

        assertThat(removed).as("last things first").containsExactly("c", "b", "a");
        assertThat(world).as("what the run did not create stays").containsExactly("other");
        final Checkpoint checkpoint = result.files().readCheckpoint();
        assertThat(checkpoint.status()).as("the run cannot be mistaken for a stopped one").isEqualTo(RunStatus.CLEANED);
        assertThat(checkpoint.created()).as("nothing is left to remove").isEmpty();
        assertThatThrownBy(() -> resume(result)).as("nothing is left to resume")
                .isInstanceOf(RunRefusedException.class);
    }

    @Test
    void doesNotRemoveWhatTheRunFound() throws Exception {
        world.add("b");
        final RunResult stopped = run();

        runner().clean(stopped.files());

        assertThat(world).as("what the run only found stays").containsExactly("b");
    }

    @Test
    void keepsWhatCouldNotBeRemovedRegistered() throws Exception {
        final RunResult result = run();
        final Bindings broken = Bindings.builder().cleaner("thing", name -> {
            if (name.equals("b")) {
                throw new IllegalStateException("in use");
            }
        }).build();

        assertThatThrownBy(() -> new Runner(broken, directory, RunListener.NONE).clean(result.files())).as("the resource cannot be removed")
                .hasMessage("in use");

        assertThat(result.files().readCheckpoint().created()).as("the failed one and those before it")
                .extracting(Checkpoint.Resource::name)
                .containsExactly("a", "b");
        runner().clean(result.files());
        assertThat(removed).as("cleaning up can be repeated").containsExactly("b", "a");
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
                List.of(), List.of(new Variant(Map.of(), List.of(a.call(), b.call(), c.call()))));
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
