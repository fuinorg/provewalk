package org.fuin.provewalk.surface.desktop;

import java.io.IOException;
import java.util.List;

/** The bus on which apps describe themselves to screen readers. */
interface AccessibilityBus extends AutoCloseable {

    /** Sends a question and does not wait, so that many can be on their way together. */
    Answer ask(Question question) throws IOException;

    /** The path under which {@link Frame} is reached on this bus. */
    String framePath();

    @Override
    void close();

    /**
     * A question to an app.
     *
     * @param name Whom it is for.
     * @param path The object that is asked.
     * @param type The interface.
     * @param member The method.
     * @param signature Types of the arguments as D-Bus writes them, or empty.
     * @param arguments The arguments.
     */
    record Question(String name, String path, String type, String member, String signature, List<Object> arguments) {
    }

    /** What comes back. */
    @FunctionalInterface
    interface Answer {

        /**
         * Waits for it.
         *
         * @return The values. A D-Bus array or structure is a {@link List}, and a variant is its value.
         * @throws UnansweredException Nothing useful came back, for example because the object is gone.
         * @throws IOException The bus itself is gone.
         */
        List<Object> await() throws IOException, UnansweredException, InterruptedException;
    }

    /** The one who was asked refused, did not answer in time, or is gone. */
    final class UnansweredException extends Exception {

        private static final long serialVersionUID = 1L;

        UnansweredException(String message) {
            super(message);
        }
    }
}
