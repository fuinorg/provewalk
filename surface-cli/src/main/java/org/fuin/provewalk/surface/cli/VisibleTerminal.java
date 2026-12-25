package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.fuin.provewalk.core.RecordingMark;

/** A terminal in which a viewer watches how commands are typed and what they answer. */
public final class VisibleTerminal {

    /**
     * How fast a presentation is.
     *
     * @param key Time between two typed characters.
     * @param thinking Time in front of an empty prompt.
     * @param enter Time between the last character and running the command.
     * @param reading Time for reading what a command answered, or a note.
     */
    public record Pace(Duration key, Duration thinking, Duration enter, Duration reading) {

        /** Slow enough to read along. */
        public static final Pace VIEWER = new Pace(
                Duration.ofMillis(55), Duration.ofMillis(1200), Duration.ofMillis(600), Duration.ofSeconds(4));

        /** Without any pause, for tests. */
        public static final Pace NONE = new Pace(Duration.ZERO, Duration.ZERO, Duration.ZERO, Duration.ZERO);
    }

    private static final String CLEAR = "\u001b[H\u001b[2J\u001b[3J";

    private static final String PROMPT = "\u001b[1;32m";

    private static final String NOTE = "\u001b[3;36m";

    private static final String PLAIN = "\u001b[0m";

    private final PrintStream screen;

    private final Optional<Redirect> input;

    private final Redirect output;

    private final Path home;

    private final Pace pace;

    private Path directory;

    /**
     * Creates a terminal.
     *
     * @param screen Shows what the viewer sees typed.
     * @param output Where commands write to. It leads to the same screen.
     * @param home Directory in which the terminal starts, shown as {@code ~}.
     * @param pace How fast it is.
     */
    public VisibleTerminal(PrintStream screen, Redirect output, Path home, Pace pace) {
        this(screen, Optional.empty(), output, home, pace);
    }

    private VisibleTerminal(PrintStream screen, Optional<Redirect> input, Redirect output, Path home, Pace pace) {
        this.screen = screen;
        this.input = input;
        this.output = output;
        this.home = home;
        this.pace = pace;
        this.directory = home;
    }

    /**
     * The terminal in which this process runs. Commands read from it and write to it directly. Many use
     * colors only if both lead to a terminal.
     *
     * @param home Directory in which the terminal starts, shown as {@code ~}.
     */
    public static VisibleTerminal ofThisProcess(Path home, Pace pace) {
        return new VisibleTerminal(System.out, Optional.of(Redirect.INHERIT), Redirect.INHERIT, home, pace);
    }

    /** Empties the screen and shows the prompt. */
    public void clear() {
        screen.print(CLEAR);
        prompt();
    }

    /** Shows a remark to the viewer. It is not a command and looks different from one. */
    public void note(String text) throws InterruptedException {
        screen.print("\r" + NOTE + "# " + text + PLAIN + "\n\n");
        prompt();
        read();
    }

    /**
     * Types a command, after changing to its directory if necessary. The caller runs it and calls {@link #ended()}.
     *
     * @return The directory the viewer sees, in which the command must run.
     */
    Path type(Command command) throws InterruptedException {
        mark(RecordingMark.TERMINAL);
        final Path target = command.directory().orElse(directory);
        if (!target.equals(directory)) {
            line("cd " + shown(target));
            directory = target;
            prompt();
        }
        line(command.toString());
        return directory;
    }

    /**
     * Types an answer after leaving time to read the question. The command's own terminal shows what is typed. Enter is
     * not pressed.
     */
    void answer(String text, Audience.Keyboard keyboard) throws IOException, InterruptedException {
        read();
        for (final int character : text.codePoints().toArray()) {
            keyboard.type(Character.toString(character));
            pause(pace.key());
        }
        pause(pace.enter());
        mark(RecordingMark.WAITING);
    }

    /** Leaves the viewer time to read what is on the screen. */
    public void read() throws InterruptedException {
        mark(RecordingMark.WATCHING);
        pause(pace.reading());
    }

    /** Shows what a command writes from now on. */
    Screen show(InputStream written) {
        return Screen.show(screen, written);
    }

    /** Shows a command that was typed before. */
    void again(Command command) {
        screen.print(command + "\n");
    }

    /** Shows the next prompt and leaves time for reading the answer. */
    void ended() throws InterruptedException {
        screen.print('\n');
        prompt();
        read();
    }

    /** Where commands without an input of their own read from, if not from an empty one. */
    Optional<Redirect> input() {
        return input;
    }

    /** Where commands write to. */
    Redirect output() {
        return output;
    }

    private void line(String text) throws InterruptedException {
        mark(RecordingMark.WATCHING);
        pause(pace.thinking());
        for (final int character : text.codePoints().toArray()) {
            screen.print(Character.toString(character));
            screen.flush();
            pause(pace.key());
        }
        pause(pace.enter());
        screen.print('\n');
        mark(RecordingMark.WAITING);
    }

    private void mark(String mark) {
        screen.print(mark);
        screen.flush();
    }

    private void prompt() {
        screen.print(PROMPT + shown(directory) + " $" + PLAIN + " ");
        screen.flush();
    }

    private String shown(Path path) {
        if (path.equals(home)) {
            return "~";
        }
        return path.startsWith(home) ? "~/" + home.relativize(path) : path.toString();
    }

    private static void pause(Duration duration) throws InterruptedException {
        Thread.sleep(duration.toMillis());
    }
}
