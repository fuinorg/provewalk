package org.fuin.provewalk.surface.cli;

/** A command did not succeed. The message contains the end of what it printed. */
public final class CommandFailedException extends Exception {

    private static final long serialVersionUID = 1L;

    private static final int MOST_CHARACTERS = 2000;

    CommandFailedException(String message, String out, String err) {
        super(message + tail("standard error", err) + tail("standard output", out));
    }

    private static String tail(String name, String text) {
        final String content = text.strip();
        if (content.isEmpty()) {
            return "";
        }
        return "\n" + name + ":\n"
                + (content.length() > MOST_CHARACTERS
                        ? "..." + content.substring(content.length() - MOST_CHARACTERS)
                        : content);
    }
}
