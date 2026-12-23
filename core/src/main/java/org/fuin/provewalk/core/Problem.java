package org.fuin.provewalk.core;

/**
 * A reason why a journey cannot run.
 *
 * @param line Line in the feature file.
 * @param message What is wrong.
 */
public record Problem(int line, String message) {

    @Override
    public String toString() {
        return "line " + line + ": " + message;
    }
}
