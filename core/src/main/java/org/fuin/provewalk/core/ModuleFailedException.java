package org.fuin.provewalk.core;

import org.jspecify.annotations.Nullable;

/** Ends the running module and with it the run. */
final class ModuleFailedException extends Exception {

    private static final long serialVersionUID = 1L;

    ModuleFailedException(String reason, @Nullable Throwable cause) {
        super(reason, cause);
    }
}
