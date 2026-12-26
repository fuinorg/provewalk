package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** What a command has written at its terminal, as the system program {@code script} keeps it in a file. */
final class Typescript {

    /** Colors and other control sequences. */
    private static final Pattern CONTROL =
            Pattern.compile("\u001b\\[[0-?]*[ -/]*[@-~]|\u001b[()][0-9A-Z]|\u001b\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)");

    /** What is left besides the control sequences, such as a carriage return. */
    private static final Pattern UNREADABLE = Pattern.compile("[\\p{Cntrl}&&[^\n\t]]");

    /** The first line and the last one, which {@code script} adds in the language of the account. */
    private static final Pattern NOT_WRITTEN =
            Pattern.compile("\\A[^\n]*(?:\n|\\z)|\n[^\n]*\\[COMMAND_EXIT_CODE=\"[0-9]+\"\\]\n?\\z");

    /** A narrow terminal breaks lines, and full-screen programs move the cursor instead of writing spaces. */
    private static final Pattern SPACE = Pattern.compile("\\s+");

    private final Path file;

    private int from;

    Typescript(Path file) {
        this.file = file;
    }

    /**
     * Looks for a text after the last one that was found. Spaces and line breaks are not compared.
     *
     * @return Whether it is there. The next search then begins behind it.
     */
    boolean find(String text) throws IOException {
        final String wanted = SPACE.matcher(text).replaceAll("");
        final int found = SPACE.matcher(text()).replaceAll("").indexOf(wanted, from);
        if (found < 0) {
            return false;
        }
        from = found + wanted.length();
        return true;
    }

    /** Everything written so far, without colors and other control sequences. */
    String text() throws IOException {
        if (Files.notExists(file)) {
            return "";
        }
        final String all = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        return CONTROL.matcher(NOT_WRITTEN.matcher(all).replaceAll("")).replaceAll("");
    }

    /** Only what can be read of a text that was written for a terminal. */
    static String readable(String text) {
        return UNREADABLE.matcher(CONTROL.matcher(text).replaceAll("")).replaceAll("");
    }
}
