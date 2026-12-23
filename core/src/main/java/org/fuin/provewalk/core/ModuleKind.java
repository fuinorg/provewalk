package org.fuin.provewalk.core;

/** Purpose of a module within a journey. */
public enum ModuleKind {

    /** A person does something. */
    ACTION,

    /** Something happens without a person. */
    WAIT,

    /** The environment is prepared, checked, or cleaned up. */
    ENVIRONMENT,

    /** Something goes wrong on purpose. */
    DISRUPTION
}
