package org.fuin.provewalk.core;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * How a run ended.
 *
 * @param files Directory of the run.
 * @param variant The variant that ran.
 * @param resumed Whether the run was resumed. Such a run is not a clean run.
 * @param passed Modules that passed since the run began or was resumed, in order.
 * @param stop Why the run stopped, or empty if all modules passed.
 */
public record RunResult(RunFiles files, Variant variant, boolean resumed, List<Passed> passed, Optional<Stop> stop) {

    /** Copies the list. */
    public RunResult {
        passed = List.copyOf(passed);
    }

    /** A module that passed and how long it took. */
    public record Passed(Call call, Duration duration) {
    }

    /**
     * The module at which a run stopped.
     *
     * @param call The module and its parameters.
     * @param phase Where in the module it happened.
     * @param reason What was expected and what was found.
     * @param cause The exception, if there was one.
     */
    public record Stop(Call call, Phase phase, String reason, Optional<Throwable> cause) {
    }

    /** Name of the run. */
    public String run() {
        return files.run();
    }

    /** Final state of the run. */
    public RunStatus status() {
        return stop.isPresent() ? RunStatus.STOPPED : RunStatus.PASSED;
    }
}
