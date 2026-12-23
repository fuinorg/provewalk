package org.fuin.provewalk.core;

/** A saved run cannot be resumed or cleaned up as it is. Nothing was changed. */
public final class RunRefusedException extends Exception {

    private static final long serialVersionUID = 1L;

    RunRefusedException(String message) {
        super(message);
    }
}
