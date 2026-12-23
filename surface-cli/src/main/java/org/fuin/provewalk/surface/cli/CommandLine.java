package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.fuin.provewalk.core.Timeline;

/** Runs commands on this machine. Only a command that asks something gets a terminal. */
public final class CommandLine {

    private final Optional<Timeline> timeline;

    private final Optional<VisibleTerminal> terminal;

    private CommandLine(Optional<Timeline> timeline, Optional<VisibleTerminal> terminal) {
        this.timeline = timeline;
        this.terminal = terminal;
    }

    /** For surfaces: every command is recorded in the timeline. */
    public static CommandLine recordedIn(Timeline timeline) {
        return new CommandLine(Optional.of(timeline), Optional.empty());
    }

    /** For readers: nothing is recorded. */
    public static CommandLine unrecorded() {
        return new CommandLine(Optional.empty(), Optional.empty());
    }

    /** Types every command into a terminal and lets it write there. The result then contains no output. */
    public CommandLine visibleIn(VisibleTerminal visible) {
        return new CommandLine(timeline, Optional.of(visible));
    }

    /**
     * Runs a command to its end.
     *
     * @throws CommandFailedException The command did not end in time. It and the processes it started are ended.
     * @throws IOException The command could not be started.
     */
    public CommandResult run(Command command) throws IOException, InterruptedException, CommandFailedException {
        // Files instead of pipes: a background process that keeps the output open cannot block the runner.
        final Path files = Files.createTempDirectory("provewalk-command");
        try {
            return run(command, files);
        } finally {
            for (final String name : List.of("in", "out", "err", "typescript")) {
                Files.deleteIfExists(files.resolve(name));
            }
            Files.delete(files);
        }
    }

    private CommandResult run(Command command, Path files)
            throws IOException, InterruptedException, CommandFailedException {
        final Path in = Files.writeString(files.resolve("in"), command.input().orElse(""));
        final Path out = files.resolve("out");
        final Path err = files.resolve("err");
        final Path typescript = files.resolve("typescript");
        final boolean asks = !command.answers().isEmpty();
        final Optional<Redirect> typed =
                command.input().isPresent() ? Optional.empty() : terminal.flatMap(VisibleTerminal::input);
        final ProcessBuilder builder = new ProcessBuilder(asks ? Dialog.words(command, typescript) : command.words())
                .redirectInput(asks ? Redirect.PIPE : typed.orElse(Redirect.from(in.toFile())))
                .redirectOutput(terminal.map(VisibleTerminal::output).orElse(Redirect.to(out.toFile())))
                .redirectError(terminal.map(VisibleTerminal::output).orElse(Redirect.to(err.toFile())));
        if (asks) {
            // A program at a terminal needs to know its kind, also when this process has none.
            builder.environment().putIfAbsent("TERM", "xterm-256color");
        }
        command.directory().ifPresent(directory -> builder.directory(directory.toFile()));

        if (terminal.isPresent()) {
            builder.directory(terminal.get().type(command).toFile());
        }
        timeline.ifPresent(t -> t.record("command", Map.of("command", command.words())));
        final long end = System.nanoTime() + command.limit().toNanos();
        final Process process = builder.start();
        try {
            timeline.ifPresent(t -> t.process(process.toHandle()));
            if (asks) {
                new Dialog(process, typescript, timeline, terminal).answer(command, end);
            }
            if (!process.waitFor(end - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                throw new CommandFailedException(
                        "\"" + command + "\" did not end within " + command.limit().toSeconds() + " s",
                        read(out), read(err));
            }
        } finally {
            if (process.isAlive()) {
                end(process);
            }
        }
        timeline.ifPresent(t -> t.record("command-ended", Map.of("exitCode", process.exitValue())));
        if (terminal.isPresent()) {
            terminal.get().ended();
        }
        return new CommandResult(command, process.exitValue(), read(out), read(err));
    }

    private static void end(Process process) {
        final List<ProcessHandle> all =
                Stream.concat(process.descendants(), Stream.of(process.toHandle())).toList();
        all.forEach(ProcessHandle::destroyForcibly);
    }

    /** Output that is not valid UTF-8 is still worth reporting, so broken characters are replaced. */
    private static String read(Path file) throws IOException {
        if (Files.notExists(file)) {
            return "";
        }
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
