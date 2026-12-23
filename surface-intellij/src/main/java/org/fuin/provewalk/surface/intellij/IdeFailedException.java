package org.fuin.provewalk.surface.intellij;

import org.jspecify.annotations.Nullable;

/** The IDE did not do what a person would expect of it. */
public final class IdeFailedException extends Exception {

    private static final long serialVersionUID = 1L;

    /** Says what was expected and what was found. */
    public IdeFailedException(String message) {
        this(message, null);
    }

    /** Says what failed, and keeps the original failure. */
    public IdeFailedException(String message, @Nullable Throwable cause) {
        super(message, cause);
    }
}
