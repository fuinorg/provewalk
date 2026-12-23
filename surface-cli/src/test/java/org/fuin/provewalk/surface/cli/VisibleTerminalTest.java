package org.fuin.provewalk.surface.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.FileOutputStream;
import java.io.PrintStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VisibleTerminalTest {

    @TempDir
    private Path home;

    @Test
    void showsPromptCommandAndAnswerInTheOrderAViewerExpects() throws Exception {
        final Path screen = home.resolve("screen");
        final Path project = Files.createDirectory(home.resolve("project"));
        final List<String> events = new ArrayList<>();
        final CommandResult result;
        try (PrintStream out = new PrintStream(new FileOutputStream(screen.toFile(), true), true,
                StandardCharsets.UTF_8)) {
            final VisibleTerminal terminal = new VisibleTerminal(
                    out, Redirect.appendTo(screen.toFile()), home, VisibleTerminal.Pace.NONE);
            terminal.clear();
            final CommandLine commandLine =
                    CommandLine.recordedIn((event, details) -> events.add(event)).visibleIn(terminal);
            commandLine.run(Command.of("echo", "hi").in(project));
            // Without a directory of its own, a command runs where the prompt says.
            commandLine.run(Command.of("sh", "-c", "basename $PWD"));
            terminal.note("A remark");
            result = commandLine.run(Command.of("sh", "-c", "exit 3").in(project));
        }

        final String plain = Files.readString(screen).replaceAll("\u001b\\[[0-9;]*[A-Za-z]", "");
        assertThat(plain).isEqualTo("""
                ~ $ cd ~/project
                ~/project $ echo hi
                hi

                ~/project $ sh -c 'basename $PWD'
                project

                ~/project $ \r# A remark

                ~/project $ sh -c 'exit 3'

                ~/project $\s""");
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(events).hasSize(9).startsWith("command", "process", "command-ended");
    }

    @Test
    void viewerSeesTheQuestionAndTheTypedAnswer() throws Exception {
        final Path screen = home.resolve("screen");
        try (PrintStream out = new PrintStream(new FileOutputStream(screen.toFile(), true), true,
                StandardCharsets.UTF_8)) {
            final VisibleTerminal terminal = new VisibleTerminal(
                    out, Redirect.appendTo(screen.toFile()), home, VisibleTerminal.Pace.NONE);
            CommandLine.unrecorded().visibleIn(terminal)
                    .run(Command.of("sh", "-c", "printf 'Sure? '; read a; echo \"got $a\"").answering("Sure?", "yes"));
        }

        assertThat(Files.readString(screen)).contains("Sure? yes\r\ngot yes\r\n");
    }
}
