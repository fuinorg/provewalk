package org.fuin.provewalk.core;

import java.time.Duration;

/** Follows a run while it is in progress. */
public interface RunListener {

    /** Ignores everything. */
    RunListener NONE = new RunListener() {
    };

    /** A run begins. */
    default void runStarted(String run, Journey journey, Variant variant) {
    }

    /** A module begins. */
    default void moduleStarted(Call call) {
    }

    /** A module is still waiting for its outcome. Called about once a minute. */
    default void moduleWaiting(Call call, String reason, Duration elapsed) {
    }

    /** A module passed. */
    default void modulePassed(Call call, Duration duration) {
    }

    /** A run ended, passed or stopped. */
    default void runEnded(RunResult result) {
    }
}
