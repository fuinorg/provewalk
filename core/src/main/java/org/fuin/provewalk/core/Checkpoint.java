package org.fuin.provewalk.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Saved progress and results of a run. The number of completed modules is the position in the journey.
 *
 * @param run Name of the run.
 * @param journey Name of the journey.
 * @param file Absolute path of its feature file.
 * @param variant Parameter values of the variant.
 * @param status State of the run.
 * @param resumed Whether the run was resumed. Such a run is not a clean run.
 * @param created What the run created and nobody has removed yet, in order.
 * @param completed Modules that passed, in order.
 * @param current Module that is running, or was running when the runner crashed.
 * @param stopped Module that failed.
 */
public record Checkpoint(String run, String journey, String file, Map<String, String> variant, RunStatus status,
        boolean resumed, List<Resource> created, List<Completed> completed, @Nullable Current current, @Nullable Stopped stopped) {

    /** Copies the collections and keeps their order. */
    public Checkpoint {
        variant = ordered(variant);
        created = List.copyOf(created);
        completed = List.copyOf(completed);
    }

    /** Something a run created. The type selects the {@link Cleaner} that removes it. */
    public record Resource(String type, String name) {
    }

    /** A module that passed. */
    public record Completed(String module, String step, Map<String, String> results) {

        /** Copies the results and keeps their order. */
        public Completed {
            results = ordered(results);
        }
    }

    /** A module that is running. The phase is saved before it is entered. */
    public record Current(String module, String step, Phase phase, Map<String, String> results) {

        /** Copies the results and keeps their order. */
        public Current {
            results = ordered(results);
        }
    }

    /** A module that failed, with the results it had already saved. */
    public record Stopped(String module, String step, Phase phase, String reason, Map<String, String> results) {

        /** Copies the results and keeps their order. */
        public Stopped {
            results = ordered(results);
        }
    }

    /** The module at which the run ended, whether it failed or the runner crashed. */
    Optional<Current> interrupted() {
        return stopped == null
                ? Optional.ofNullable(current)
                : Optional.of(new Current(stopped.module(), stopped.step(), stopped.phase(), stopped.results()));
    }

    Checkpoint with(RunStatus newStatus, List<Resource> newCreated) {
        return new Checkpoint(run, journey, file, variant, newStatus, resumed, newCreated, completed, current, stopped);
    }

    private static Map<String, String> ordered(Map<String, String> map) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }
}
