package org.fuin.provewalk.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Saved progress and results of a run. The number of completed modules is the position in the journey.
 *
 * @param run Name of the run.
 * @param journey Name of the journey.
 * @param variant Parameter values of the variant.
 * @param status State of the run.
 * @param completed Modules that passed, in order.
 * @param current Module that is running, or was running when the runner crashed.
 * @param stopped Module that failed.
 */
public record Checkpoint(String run, String journey, Map<String, String> variant, RunStatus status,
        List<Completed> completed, @Nullable Current current, @Nullable Stopped stopped) {

    /** Copies the collections and keeps their order. */
    public Checkpoint {
        variant = ordered(variant);
        completed = List.copyOf(completed);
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

    private static Map<String, String> ordered(Map<String, String> map) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }
}
