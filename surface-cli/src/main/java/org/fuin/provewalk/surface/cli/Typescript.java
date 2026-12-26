package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What a command has written at its terminal, as the system program {@code script} keeps it in a file. */
final class Typescript {

    /** Colors and other control sequences. */
    private static final Pattern CONTROL =
            Pattern.compile("\u001b\\[[0-?]*[ -/]*[@-~]|\u001b[()][0-9A-Z]|\u001b\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)");

    /** Text between saving and restoring the cursor, such as a progress bar that is drawn again and again at the bottom. */
    private static final Pattern ASIDE = Pattern.compile("\u001b(?:7|\\[s)[^\n]{0,2000}?\u001b(?:8|\\[u)");

    /** Going to another line without a line break, as full-screen programs do. */
    private static final Pattern OTHER_LINE = Pattern.compile("\u001b\\[[0-9;]*[ABEFHdf]");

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
        return CONTROL.matcher(written()).replaceAll("");
    }

    /** Everything written so far, as it came. */
    String written() throws IOException {
        if (Files.notExists(file)) {
            return "";
        }
        return NOT_WRITTEN.matcher(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).replaceAll("");
    }

    /** All that can be read of a text that was written for a terminal. */
    static String readable(String text) {
        return UNREADABLE.matcher(CONTROL.matcher(text).replaceAll("")).replaceAll("");
    }

    /** Like {@link #readable(String)}, but of a line that was drawn again and again only what was drawn last. */
    static String drawnLast(String text) {
        final String lines = OTHER_LINE.matcher(ASIDE.matcher(text).replaceAll("")).replaceAll("\n");
        return Stream.of(CONTROL.matcher(lines).replaceAll("").split("\n", -1)).map(Typescript::lastState)
                .map(Typescript::readable).collect(Collectors.joining("\n"));
    }

    /** What follows the last carriage return that something follows. */
    private static String lastState(String line) {
        final String drawn = line.stripTrailing();
        return drawn.substring(drawn.lastIndexOf('\r') + 1);
    }
}
