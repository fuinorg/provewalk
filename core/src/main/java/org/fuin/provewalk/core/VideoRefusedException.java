package org.fuin.provewalk.core;

/** A video cannot be made, and the message says to the person why. */
public final class VideoRefusedException extends Exception {

    private static final long serialVersionUID = 1L;

    /** @param message What is missing or does not fit. */
    public VideoRefusedException(String message) {
        super(message);
    }
}
