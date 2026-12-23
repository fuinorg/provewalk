package org.fuin.provewalk.surface.cli;

import java.io.File;
import java.io.IOException;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.Path;

/** Commands run unseen and without any pause. */
final class Nobody implements Audience {

    /** A command that reads although nobody answers it finds the end at once. */
    static final Redirect NOTHING = Redirect.from(new File("/dev/null"));

    private static final View NO_VIEW = new View() {

        @Override
        public void turnAway(String note) {
            // Nobody looks.
        }

        @Override
        public void backTo(String note) {
            // Nobody looks.
        }

        @Override
        public void finish() {
            // Nothing is shown.
        }

        @Override
        public void close() {
            // No terminal was taken.
        }
    };

    @Override
    public void type(Command command, ProcessBuilder builder) {
        command.directory().ifPresent(directory -> builder.directory(directory.toFile()));
    }

    @Override
    public void connect(ProcessBuilder builder, Path out, Path err) {
        builder.redirectInput(NOTHING).redirectOutput(out.toFile()).redirectError(err.toFile());
    }

    @Override
    public void connect(ProcessBuilder builder) {
        builder.redirectOutput(Redirect.DISCARD).redirectError(Redirect.DISCARD);
    }

    @Override
    public View follow(Command command, Process process) {
        return NO_VIEW;
    }

    @Override
    public void answer(String text, Keyboard keyboard) throws IOException {
        keyboard.type(text);
    }

    @Override
    public void read() {
        // Nobody reads.
    }

    @Override
    public void ended() {
        // Nobody waits for the next prompt.
    }
}
