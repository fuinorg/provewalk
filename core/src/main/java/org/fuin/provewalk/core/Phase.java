package org.fuin.provewalk.core;

/** The part of a module that is running. */
public enum Phase {

    /** The entry is read. */
    ENTRY,

    /** The module acts. From here on, the action may already have happened. */
    ACTION,

    /** The outcome is verified. */
    OUTCOME
}
