package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.Path;
import java.util.Optional;

/** A viewer watches the commands in a visible terminal. */
final class Viewer implements Audience {

    private final VisibleTerminal terminal;

    Viewer(VisibleTerminal terminal) {
        this.terminal = terminal;
    }

    @Override
    public void type(Command command, ProcessBuilder builder) throws InterruptedException {
        builder.directory(terminal.type(command).toFile());
    }

    @Override
    public void connect(ProcessBuilder builder, Path out, Path err) {
        builder.redirectInput(terminal.input().orElse(Nobody.NOTHING))
                .redirectOutput(terminal.output()).redirectError(terminal.output());
    }

    @Override
    public void connect(ProcessBuilder builder) {
        builder.redirectOutput(Redirect.PIPE).redirectErrorStream(true);
    }

    @Override
    public View follow(Command command, Process process) throws IOException, InterruptedException {
        final Optional<OuterTerminal> outer = terminal.input().isPresent()
                ? OuterTerminal.passOnTo(process.getOutputStream())
                : Optional.empty();
        final Screen screen = terminal.show(process.getInputStream());
        return new View() {

            @Override
            public void turnAway(String note) throws InterruptedException {
                screen.hide();
                terminal.clear();
                terminal.note(note);
            }

            @Override
            public void backTo(String note) throws InterruptedException {
                terminal.clear();
                terminal.note(note);
                terminal.again(command);
                screen.showAgain();
            }

            @Override
            public void finish() throws InterruptedException {
                screen.finish();
            }

            @Override
            public void close() {
                outer.ifPresent(OuterTerminal::close);
            }
        };
    }

    @Override
    public void answer(String text, Keyboard keyboard) throws IOException, InterruptedException {
        terminal.answer(text, keyboard);
    }

    @Override
    public void read() throws InterruptedException {
        terminal.read();
    }

    @Override
    public void ended() throws InterruptedException {
        terminal.ended();
    }
}
