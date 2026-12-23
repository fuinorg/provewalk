package org.fuin.provewalk.core;

import java.util.List;

/** The explanations of a journey do not fit it. */
public final class InvalidExplanationException extends Exception {

    private static final long serialVersionUID = 1L;

    InvalidExplanationException(List<String> problems) {
        super(String.join("\n", problems));
    }
}
