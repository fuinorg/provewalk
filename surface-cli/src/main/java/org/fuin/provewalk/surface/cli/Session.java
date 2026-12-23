package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.fuin.provewalk.core.Timeline;

/**
 * A command that a person works with while it runs, such as one that asks questions or fills the whole screen. Programs
 * do this only at a terminal, so the command runs in the one that the system program {@code script} creates. It passes
 * on everything the command writes and keeps a copy, in which expected texts are found.
 */
public final class Session implements AutoCloseable {

    /** Pressing Ctrl+C. */
    public static final String CTRL_C = "\u0003";

    /** Pressing Ctrl+B. */
    public static final String CTRL_B = "\u0002";

    /** Rows and columns if this process has no terminal whose size could be used. */
    private static final String DEFAULT_SIZE = "40 120";

    private static final Pattern SIZE = Pattern.compile("[1-9][0-9]* [1-9][0-9]*");

    /** Colors and other control sequences. */
    private static final Pattern CONTROL =
            Pattern.compile("\u001b\\[[0-?]*[ -/]*[@-~]|\u001b[()][0-9A-Z]|\u001b\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)");

    /** The first line and the last one, which {@code script} adds in the language of the account. */
    private static final Pattern NOT_WRITTEN =
            Pattern.compile("\\A[^\n]*(?:\n|\\z)|\n[^\n]*\\[COMMAND_EXIT_CODE=\"[0-9]+\"\\]\n?\\z");

    /** A narrow terminal breaks lines, and full-screen programs move the cursor instead of writing spaces. */
    private static final Pattern SPACE = Pattern.compile("\\s+");

    private static final long LOOK_AGAIN_MILLIS = 100;

    /** Programs take text that arrives together with Enter for pasted text, in which Enter is only a new line. */
    private static final long BEFORE_ENTER_MILLIS = 300;

    private final Command command;

    private final Path files;

    private final Process process;

    private final OutputStream keyboard;

    private final Optional<Timeline> timeline;

    private final Optional<VisibleTerminal> terminal;

    private final Optional<OuterTerminal> outer;

    private final Optional<Screen> screen;

    private int from;

    private Session(Command command, Path files, Process process, Optional<Timeline> timeline,
            Optional<VisibleTerminal> terminal, Optional<OuterTerminal> outer, Optional<Screen> screen) {
        this.command = command;
        this.files = files;
        this.process = process;
        this.keyboard = process.getOutputStream();
        this.timeline = timeline;
        this.terminal = terminal;
        this.outer = outer;
        this.screen = screen;
    }

    /** Starts the command. Its input and answers are not used. */
    static Session start(Command command, Optional<Timeline> timeline, Optional<VisibleTerminal> terminal)
            throws IOException, InterruptedException {
        final Path files = Files.createTempDirectory("provewalk-session");
        final String[] size = size().split(" ");
        final ProcessBuilder builder = new ProcessBuilder("script", "--quiet", "--return", "--flush", "--command",
                "stty rows " + size[0] + " cols " + size[1] + "; exec " + command.quoted(),
                files.resolve("typescript").toString())
                .redirectOutput(terminal.isPresent() ? Redirect.PIPE : Redirect.DISCARD)
                .redirectErrorStream(true);
        // A program at a terminal needs to know its kind, also when this process has none.
        builder.environment().putIfAbsent("TERM", "xterm-256color");
        command.directory().ifPresent(directory -> builder.directory(directory.toFile()));
        if (terminal.isPresent()) {
            builder.directory(terminal.get().type(command).toFile());
        }
        timeline.ifPresent(t -> t.record("command", Map.of("command", command.words())));
        final Process process = builder.start();
        // A person's terminal goes with them; nothing may stay behind if this process is ended.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> CommandLine.end(process)));
        timeline.ifPresent(t -> t.process(process.toHandle()));
        final Optional<OuterTerminal> outer = terminal.flatMap(VisibleTerminal::input).isPresent()
                ? OuterTerminal.passOnTo(process.getOutputStream())
                : Optional.empty();
        return new Session(command, files, process, timeline, terminal, outer,
                terminal.map(visible -> visible.show(process.getInputStream())));
    }

    /**
     * Waits until the command has written a text after the last one that was waited for. Spaces and line breaks are not
     * compared.
     *
     * @throws CommandFailedException The text did not appear within the command's limit.
     */
    public void await(String text) throws IOException, InterruptedException, CommandFailedException {
        final String wanted = SPACE.matcher(text).replaceAll("");
        final long end = System.nanoTime() + command.limit().toNanos();
        while (true) {
            // Read after the look at the process, so that its last words are not missed.
            final boolean ended = process.waitFor(LOOK_AGAIN_MILLIS, TimeUnit.MILLISECONDS);
            final int found = SPACE.matcher(written()).replaceAll("").indexOf(wanted, from);
            if (found >= 0 && !ended) {
                from = found + wanted.length();
                return;
            }
            if (ended || System.nanoTime() > end) {
                throw new CommandFailedException("\"" + command + "\" "
                        + (ended ? "ended with exit code " + process.exitValue() : "is still running")
                        + " and did not wait for an answer to \"" + text + "\"", written(), "");
            }
        }
    }

    /**
     * Waits until the command has written nothing for a while, such as a program that has built up its screen.
     *
     * @throws CommandFailedException It did not come to rest within the command's limit.
     */
    public void awaitQuiet(Duration quiet) throws IOException, InterruptedException, CommandFailedException {
        final long end = System.nanoTime() + command.limit().toNanos();
        int length = written().length();
        long since = System.nanoTime();
        while (System.nanoTime() - since < quiet.toNanos()) {
            if (System.nanoTime() > end) {
                throw new CommandFailedException("\"" + command + "\" did not come to rest", written(), "");
            }
            Thread.sleep(LOOK_AGAIN_MILLIS);
            final int now = written().length();
            if (now != length) {
                length = now;
                since = System.nanoTime();
            }
        }
    }

    /** Types a text and presses Enter. */
    public void type(String text) throws IOException, InterruptedException {
        timeline.ifPresent(t -> t.record("typed", Map.of("text", text)));
        enter(text);
    }

    /** Waits for a question and types the answer. */
    void answer(Command.Answer answer) throws IOException, InterruptedException, CommandFailedException {
        await(answer.question());
        timeline.ifPresent(t -> t.record("answer",
                Map.of("question", answer.question(), "answer", answer.shown())));
        enter(answer.text());
    }

    /** Presses keys that are no text, one after the other. A viewer gets time to read before. */
    public void press(String... keys) throws IOException, InterruptedException {
        if (terminal.isPresent()) {
            terminal.get().read();
        }
        for (final String key : keys) {
            send(key);
            Thread.sleep(LOOK_AGAIN_MILLIS);
        }
    }

    private void enter(String text) throws IOException, InterruptedException {
        if (terminal.isPresent()) {
            terminal.get().answer(text, this::send);
        } else {
            send(text);
        }
        Thread.sleep(BEFORE_ENTER_MILLIS);
        send("\r");
    }

    private void send(String text) throws IOException {
        synchronized (keyboard) {
            keyboard.write(text.getBytes(StandardCharsets.UTF_8));
            keyboard.flush();
        }
    }

    /**
     * Waits until the command has ended.
     *
     * @throws CommandFailedException It did not end within its limit.
     */
    public CommandResult end() throws IOException, InterruptedException, CommandFailedException {
        if (!process.waitFor(command.limit().toNanos(), TimeUnit.NANOSECONDS)) {
            throw new CommandFailedException(
                    "\"" + command + "\" did not end within " + command.limit().toSeconds() + " s", written(), "");
        }
        timeline.ifPresent(t -> t.record("command-ended", Map.of("exitCode", process.exitValue())));
        final CommandResult result = new CommandResult(command, process.exitValue(), written(), "");
        if (screen.isPresent()) {
            screen.get().finish();
        }
        close();
        if (terminal.isPresent()) {
            terminal.get().ended();
        }
        return result;
    }

    /** The viewer turns to another, empty terminal. This command goes on unseen until {@link #backTo}. */
    public void turnAway(String note) throws InterruptedException {
        if (terminal.isPresent()) {
            screen.ifPresent(Screen::hide);
            terminal.get().clear();
            terminal.get().note(note);
        }
    }

    /** The viewer comes back to the terminal of this command and sees all it has written. */
    public void backTo(String note) throws InterruptedException {
        if (terminal.isPresent()) {
            terminal.get().clear();
            terminal.get().note(note);
            terminal.get().again(command);
            screen.ifPresent(Screen::showAgain);
        }
    }

    /** Whether the command is still running. */
    public boolean isOpen() {
        return process.isAlive();
    }

    /** Ends the command if it is still running. */
    @Override
    public void close() throws IOException {
        if (process.isAlive()) {
            CommandLine.end(process);
        }
        outer.ifPresent(OuterTerminal::close);
        Files.deleteIfExists(files.resolve("typescript"));
        Files.deleteIfExists(files);
    }

    private String written() throws IOException {
        final Path typescript = files.resolve("typescript");
        if (Files.notExists(typescript)) {
            return "";
        }
        final String all = new String(Files.readAllBytes(typescript), StandardCharsets.UTF_8);
        return CONTROL.matcher(NOT_WRITTEN.matcher(all).replaceAll("")).replaceAll("");
    }

    private static String size() throws IOException, InterruptedException {
        return OuterTerminal.stty("size").filter(size -> SIZE.matcher(size).matches()).orElse(DEFAULT_SIZE);
    }
}
