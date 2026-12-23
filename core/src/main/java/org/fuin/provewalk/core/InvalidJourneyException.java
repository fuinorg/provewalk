package org.fuin.provewalk.core;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/** A journey was refused before any module acted. */
public final class InvalidJourneyException extends Exception {

    private static final long serialVersionUID = 1L;

    private final transient List<Problem> problems;

    InvalidJourneyException(Path file, List<Problem> problems) {
        super(problems.stream().map(p -> "\n  " + p).collect(Collectors.joining("", file + " is not valid:", "")));
        this.problems = List.copyOf(problems);
    }

    /** Everything that is wrong with the journey. */
    public List<Problem> problems() {
        return problems;
    }
}
