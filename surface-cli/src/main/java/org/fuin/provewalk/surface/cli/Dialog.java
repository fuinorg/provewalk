package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.fuin.provewalk.core.Timeline;

/**
 * Answers the questions of a command. Programs ask only at a terminal, so the command runs in the one that the system
 * program {@code script} creates. It passes on everything the command writes and keeps a copy, in which the questions
 * are found.
 */
final class Dialog {

    /** Rows and columns if this process has no terminal whose size could be used. */
    private static final String DEFAULT_SIZE = "40 120";

    private static final Pattern SIZE = Pattern.compile("[1-9][0-9]* [1-9][0-9]*");

    /** Colors and other control sequences, and the line breaks of a narrow terminal. */
    private static final Pattern NOT_TEXT =
            Pattern.compile("\u001b\\[[0-?]*[ -/]*[@-~]|\u001b\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)|[\r\n]");

    private static final long LOOK_AGAIN_MILLIS = 100;

    private final Process process;

    private final Path typescript;

    private final Optional<Timeline> timeline;

    private final Optional<VisibleTerminal> terminal;

    /**
     * Creates a dialog.
     *
     * @param process The running command, started with {@link #words}.
     * @param typescript Copy of what the command writes.
     * @param timeline Records the answers.
     * @param terminal Shows the viewer how the answers are typed.
     */
    Dialog(Process process, Path typescript, Optional<Timeline> timeline, Optional<VisibleTerminal> terminal) {
        this.process = process;
        this.typescript = typescript;
        this.timeline = timeline;
        this.terminal = terminal;
    }

    /** What to start so that the command runs in a terminal and leaves a copy of its output. */
    static List<String> words(Command command, Path typescript) throws IOException, InterruptedException {
        final String[] size = size().split(" ");
        return List.of("script", "--quiet", "--return", "--flush", "--command",
                "stty rows " + size[0] + " cols " + size[1] + "; exec " + command.quoted(), typescript.toString());
    }

    /**
     * Gives all answers.
     *
     * @param end When the command must have ended, as {@link System#nanoTime()}.
     * @throws CommandFailedException A question did not appear.
     */
    void answer(Command command, long end) throws IOException, InterruptedException, CommandFailedException {
        // Closing it would tell the command that the person has left, so it stays open.
        final Writer keyboard = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
        int from = 0;
        for (final Command.Answer answer : command.answers()) {
            from = await(command, answer.question(), from, end);
            timeline.ifPresent(t -> t.record("answer",
                    Map.of("question", answer.question(), "answer", answer.shown())));
            if (terminal.isPresent()) {
                terminal.get().answer(answer.text(), keyboard);
            } else {
                keyboard.write(answer.text() + "\n");
                keyboard.flush();
            }
        }
    }

    /** Waits for a question and returns the position after it, so that the next one is not found in the same place. */
    private int await(Command command, String question, int from, long end)
            throws IOException, InterruptedException, CommandFailedException {
        while (true) {
            // Read after the look at the process, so that its last words are not missed.
            final boolean ended = process.waitFor(LOOK_AGAIN_MILLIS, TimeUnit.MILLISECONDS);
            final String text = text();
            final int found = text.indexOf(question, from);
            if (found >= 0 && !ended) {
                return found + question.length();
            }
            if (ended || System.nanoTime() > end) {
                throw new CommandFailedException("\"" + command + "\" "
                        + (ended ? "ended with exit code " + process.exitValue() : "is still running")
                        + " and did not wait for an answer to \"" + question + "\"", text, "");
            }
        }
    }

    private String text() throws IOException {
        if (Files.notExists(typescript)) {
            return "";
        }
        return NOT_TEXT.matcher(new String(Files.readAllBytes(typescript), StandardCharsets.UTF_8)).replaceAll("");
    }

    private static String size() throws IOException, InterruptedException {
        final Process stty = new ProcessBuilder("stty", "size")
                .redirectInput(Redirect.INHERIT).redirectError(Redirect.DISCARD).start();
        final String size = new String(stty.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        return stty.waitFor() == 0 && SIZE.matcher(size).matches() ? size : DEFAULT_SIZE;
    }
}
