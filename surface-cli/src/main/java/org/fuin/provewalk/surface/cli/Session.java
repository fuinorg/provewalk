package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.fuin.provewalk.core.Timeline;
import org.jspecify.annotations.Nullable;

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

    private static final String TYPESCRIPT = "typescript";

    private static final long END_SECONDS = 5;

    private static final long LOOK_AGAIN_MILLIS = 100;

    /** Programs take text that arrives together with Enter for pasted text, in which Enter is only a new line. */
    private static final long BEFORE_ENTER_MILLIS = 300;

    private final Command command;

    private final Path directory;

    private final Typescript typescript;

    private final Process process;

    private final OutputStream keyboard;

    private final Timeline timeline;

    private final Audience audience;

    private final Audience.View view;

    private final Secrets secrets;

    private volatile @Nullable String last;

    /** A person's terminal goes with them; nothing may stay behind if this process is ended. */
    private final ShutdownHook hook;

    private Session(Command command, Path directory, Path typescript, Process process, Timeline timeline,
            Audience audience, Secrets secrets) throws IOException, InterruptedException {
        this.command = command;
        this.directory = directory;
        this.typescript = new Typescript(typescript);
        this.process = process;
        this.keyboard = process.getOutputStream();
        this.timeline = timeline;
        this.audience = audience;
        this.secrets = secrets;
        this.hook = ShutdownHook.register(() -> CommandLine.end(process));
        this.view = audience.follow(command, process);
    }

    /** Starts the command. Its answers are not used. */
    static Session start(Command command, Timeline timeline, Audience audience, Secrets secrets)
            throws IOException, InterruptedException {
        final Path directory = Files.createTempDirectory("provewalk-session");
        final Path typescript = directory.resolve(TYPESCRIPT);
        final String[] size = size().split(" ");
        final ProcessBuilder builder = new ProcessBuilder("script", "--quiet", "--return", "--flush", "--command",
                "stty rows " + size[0] + " cols " + size[1] + "; exec " + command.quoted(), typescript.toString());
        // A program at a terminal needs to know its kind, also when this process has none.
        builder.environment().putIfAbsent("TERM", "xterm-256color");
        audience.connect(builder);
        audience.type(command, builder);
        timeline.record("command", Map.of("command", command.words()));
        final Process process = builder.start();
        timeline.process(process.toHandle());
        final Session session = new Session(command, directory, typescript, process, timeline, audience, secrets);
        timeline.terminal(session::shown);
        return session;
    }

    /**
     * Waits until the command has written a text after the last one that was waited for. Spaces and line breaks are not
     * compared.
     *
     * @throws CommandFailedException The text did not appear within the command's limit.
     */
    public void await(String text) throws IOException, InterruptedException, CommandFailedException {
        timeline.terminal(this::shown);
        final long end = System.nanoTime() + command.limit().toNanos();
        while (true) {
            // Read after the look at the process, so that its last words are not missed.
            final boolean ended = process.waitFor(LOOK_AGAIN_MILLIS, TimeUnit.MILLISECONDS);
            if (!ended && typescript.find(text)) {
                return;
            }
            if (ended || System.nanoTime() > end) {
                throw new CommandFailedException("\"" + command + "\" "
                        + (ended ? "ended with exit code " + process.exitValue() : "is still running")
                        + " and did not wait for an answer to \"" + text + "\"", typescript.text(), "");
            }
        }
    }

    /**
     * Waits until the command has written nothing for a while, such as a program that has built up its screen. One that has
     * not written anything yet is still starting.
     *
     * @throws CommandFailedException It did not come to rest within the command's limit.
     */
    public void awaitQuiet(Duration quiet) throws IOException, InterruptedException, CommandFailedException {
        final long end = System.nanoTime() + command.limit().toNanos();
        int length = typescript.text().length();
        long since = System.nanoTime();
        while (System.nanoTime() - since < quiet.toNanos()) {
            if (System.nanoTime() > end) {
                throw new CommandFailedException("\"" + command + "\" did not come to rest", typescript.text(), "");
            }
            Thread.sleep(LOOK_AGAIN_MILLIS);
            final int now = typescript.text().length();
            if (now != length || now == 0 && isOpen()) {
                length = now;
                since = System.nanoTime();
            }
        }
    }

    /** Types a text and presses Enter. */
    public void type(String text) throws IOException, InterruptedException {
        timeline.record("typed", Map.of("text", text));
        timeline.terminal(this::shown);
        enter(text);
    }

    /** Waits for a question and types the answer. */
    void answer(Command.Answer answer) throws IOException, InterruptedException, CommandFailedException {
        await(answer.question());
        timeline.record("answer", Map.of("question", answer.question(), "answer", answer.shown()));
        if (answer.secret()) {
            secrets.add(answer.text());
        }
        timeline.terminal(this::shown);
        enter(answer.text());
    }

    /** Presses keys that are no text, one after the other. A viewer gets time to read before. */
    public void press(String... keys) throws IOException, InterruptedException {
        audience.read();
        timeline.terminal(this::shown);
        for (final String key : keys) {
            send(key);
            Thread.sleep(LOOK_AGAIN_MILLIS);
        }
    }

    private void enter(String text) throws IOException, InterruptedException {
        audience.answer(text, this::send);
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
                    "\"" + command + "\" did not end within " + command.limit().toSeconds() + " s", typescript.text(), "");
        }
        timeline.record("command-ended", Map.of("exitCode", process.exitValue()));
        final CommandResult result = new CommandResult(command, process.exitValue(), typescript.text(), "");
        view.finish();
        close();
        audience.ended();
        return result;
    }

    /** The viewer turns to another, empty terminal. This command goes on unseen until {@link #backTo}. */
    public void turnAway(String note) throws InterruptedException {
        view.turnAway(note);
    }

    /** The viewer comes back to the terminal of this command and sees all it has written. */
    public void backTo(String note) throws InterruptedException {
        view.backTo(note);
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
            // It ends a moment after it was told to, and until then it is open and may still write.
            process.onExit().completeOnTimeout(process, END_SECONDS, TimeUnit.SECONDS).join();
        }
        hook.cancel();
        view.close();
        if (last == null) {
            last = shown();
        }
        Files.deleteIfExists(directory.resolve(TYPESCRIPT));
        Files.deleteIfExists(directory);
    }

    /** What a person could read at the terminal, also after it is closed. */
    private String shown() {
        final String closed = last;
        if (closed != null) {
            return closed;
        }
        try {
            return "$ " + command + "\n" + secrets.hide(Typescript.readable(typescript.text()));
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read the terminal of \"" + command + "\"", ex);
        }
    }

    private static String size() throws IOException, InterruptedException {
        return OuterTerminal.stty("size").filter(size -> SIZE.matcher(size).matches()).orElse(DEFAULT_SIZE);
    }
}
