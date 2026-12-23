package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * The terminal in which this process runs, while a command uses the whole of it. Full-screen programs ask the terminal
 * what it can do. Its replies arrive like typed text, so they are passed on to the command and not shown.
 */
final class OuterTerminal {

    private static final long LOOK_AGAIN_MILLIS = 10;

    private final String before;

    private final Thread hook;

    private volatile boolean closed;

    private OuterTerminal(String before) {
        this.before = before;
        this.hook = new Thread(this::restore);
    }

    /** Starts passing on, or does nothing if this process has no terminal. */
    static Optional<OuterTerminal> passOnTo(OutputStream keyboard) throws IOException, InterruptedException {
        final Optional<String> before = stty("-g");
        if (before.isEmpty() || stty("-echo", "-icanon", "-icrnl", "min", "1").isEmpty()) {
            return Optional.empty();
        }
        final OuterTerminal terminal = new OuterTerminal(before.get());
        Runtime.getRuntime().addShutdownHook(terminal.hook);
        final Thread thread = new Thread(() -> terminal.passOn(keyboard), "terminal-replies");
        thread.setDaemon(true);
        thread.start();
        return Optional.of(terminal);
    }

    private void passOn(OutputStream keyboard) {
        try {
            while (!closed) {
                final int available = System.in.available();
                if (available > 0) {
                    final byte[] typed = System.in.readNBytes(available);
                    synchronized (keyboard) {
                        keyboard.write(typed);
                        keyboard.flush();
                    }
                }
                Thread.sleep(LOOK_AGAIN_MILLIS);
            }
        } catch (IOException ex) {
            // The command has ended and reads no more.
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /** Makes the terminal behave as before. */
    void close() {
        if (!closed) {
            Runtime.getRuntime().removeShutdownHook(hook);
            restore();
        }
    }

    private void restore() {
        closed = true;
        try {
            stty(before);
        } catch (IOException ex) {
            throw new IllegalStateException("The terminal could not be restored; \"reset\" does it", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /** Reads or changes the settings of the terminal. The result is empty if there is none. */
    static Optional<String> stty(String... arguments) throws IOException, InterruptedException {
        final String[] words = new String[arguments.length + 1];
        words[0] = "stty";
        System.arraycopy(arguments, 0, words, 1, arguments.length);
        final Process stty = new ProcessBuilder(words)
                .redirectInput(Redirect.INHERIT).redirectError(Redirect.DISCARD).start();
        final String answer = new String(stty.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        return stty.waitFor() == 0 ? Optional.of(answer) : Optional.empty();
    }
}
