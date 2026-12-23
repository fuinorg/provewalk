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

    /** A resumed run decided how to treat a module that ran before. */
    default void moduleRechecked(Call call, String decision) {
    }

    /** A module is still waiting for its outcome. Called about once a minute. */
    default void moduleWaiting(Call call, String reason, Duration elapsed) {
    }

    /** A module passed. */
    default void modulePassed(Call call, Duration duration) {
    }

    /** Something a run created was removed. */
    default void removed(Checkpoint.Resource resource) {
    }

    /** A run ended, passed or stopped. */
    default void runEnded(RunResult result) {
    }
}
