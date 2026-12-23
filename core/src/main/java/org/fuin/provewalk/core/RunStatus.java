package org.fuin.provewalk.core;

/** State of a run. */
public enum RunStatus {

    /** Modules are running, or the runner crashed. */
    RUNNING,

    /** A module failed. Everything is left as it was. */
    STOPPED,

    /** All modules passed. */
    PASSED,

    /** Everything the run created was removed. */
    CLEANED
}
