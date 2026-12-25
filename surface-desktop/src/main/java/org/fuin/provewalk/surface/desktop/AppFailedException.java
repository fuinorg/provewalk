package org.fuin.provewalk.surface.desktop;

/** The app did not do what a person expects. */
public final class AppFailedException extends Exception {

    private static final long serialVersionUID = 1L;

    /** @param message What was expected, and what was seen instead. */
    public AppFailedException(String message) {
        super(message);
    }
}
