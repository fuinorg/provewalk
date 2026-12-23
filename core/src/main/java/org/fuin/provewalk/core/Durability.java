package org.fuin.provewalk.core;

/** How long an outcome holds. */
public enum Durability {

    /** Still true later in the journey. */
    LASTING,

    /** Consumed or changed by a later module. */
    TRANSIENT
}
