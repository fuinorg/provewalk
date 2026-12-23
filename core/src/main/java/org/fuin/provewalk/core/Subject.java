package org.fuin.provewalk.core;

/** What an outcome verifies. */
public enum Subject {

    /** The actual state, read independently of the surface that acted. */
    WORLD,

    /** What a surface shows, compared with an independent reader. */
    DISPLAY
}
