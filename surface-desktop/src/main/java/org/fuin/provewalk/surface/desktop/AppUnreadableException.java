package org.fuin.provewalk.surface.desktop;

import java.io.IOException;

/**
 * What the app shows could not be read at this moment, for example because it changed meanwhile or does not answer. This
 * says nothing about what it shows. {@link App} looks again until its limit.
 */
public final class AppUnreadableException extends IOException {

    private static final long serialVersionUID = 1L;

    /** With the reason. */
    public AppUnreadableException(String message, Throwable cause) {
        super(message, cause);
    }
}
