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
import org.fuin.provewalk.core.RecordingMark;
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

        final String plain = shown(screen).replaceAll("\u001b\\[[0-9;]*[A-Za-z]", "");
        assertThat(plain).as("the whole screen without colors").isEqualTo("""
                ~ $ cd ~/project
                ~/project $ echo hi
                hi

                ~/project $ sh -c 'basename $PWD'
                project

                ~/project $ \r# A remark

                ~/project $ sh -c 'exit 3'

                ~/project $\s""");
        assertThat(Files.readString(screen)).as("a recording knows when the viewer waits").containsSubsequence(
                RecordingMark.TERMINAL, RecordingMark.WATCHING, "echo hi", RecordingMark.WAITING, "hi\n", RecordingMark.WATCHING);
        assertThat(result.exitCode()).as("the exit code of the last command").isEqualTo(3);
        assertThat(events).as("the timeline is the same as without a viewer")
                .hasSize(9).startsWith("command", "process", "command-ended");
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

        assertThat(shown(screen)).as("the terminal shows what is typed")
                .contains("Sure? yes\r\ngot yes\r\n");
    }

    @Test
    void viewerTurnsToASecondTerminalAndBack() throws Exception {
        final Path go = home.resolve("go");
        final Path screen = home.resolve("screen");
        try (PrintStream out = new PrintStream(new FileOutputStream(screen.toFile(), true), true,
                StandardCharsets.UTF_8)) {
            final CommandLine commandLine = CommandLine.unrecorded().visibleIn(new VisibleTerminal(
                    out, Redirect.appendTo(screen.toFile()), home, VisibleTerminal.Pace.NONE));
            try (Session first = commandLine.open(Command.shell(
                    "echo begin; while [ ! -e go ]; do sleep 0.1; done; echo unseen; sleep 1; echo end"))) {
                first.await("begin");
                first.turnAway("In a second terminal");
                Files.createFile(go);
                first.await("unseen");
                commandLine.run(Command.of("echo", "second"));
                assertThat(shown(screen)).as("the first command goes on unseen")
                        .containsSubsequence("begin", "# In a second terminal", "second\n")
                        .doesNotContain("unseen\r");
                first.backTo("Back in the first terminal");
                first.end();
            }
        }

        assertThat(shown(screen)).as("everything the first command wrote")
                .containsSubsequence("# Back in the first terminal", "echo begin; while",
                "begin\r", "unseen\r", "end\r");
    }

    @Test
    void givesACommandTheTerminalOfThisProcessForReadingAndWriting(@TempDir Path directory) throws Exception {
        final Path typescript = directory.resolve("typescript");
        final String classPath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));

        final ProcessBuilder builder = new ProcessBuilder("script", "--quiet", "--return", "--command",
                "exec \"$JAVA\" " + AtATerminal.class.getName().replace("$", "\\$"), typescript.toString())
                .redirectInput(ProcessBuilder.Redirect.from(new java.io.File("/dev/null")))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        builder.environment().put("JAVA", Path.of(System.getProperty("java.home"), "bin", "java").toString());
        builder.environment().put("CLASSPATH", classPath);

        assertThat(builder.start().waitFor()).as("the program at the terminal").isZero();
        assertThat(Files.readString(typescript)).as("the command has a terminal for everything")
                .contains("terminal-0 terminal-1 terminal-2");
    }

    /** Without the marks for a recording, which no terminal shows. */
    private static String shown(Path screen) throws Exception {
        return Files.readString(screen).replaceAll("\u001b]7391;[^\u0007]*\u0007", "");
    }

    /** Started in a terminal of its own by the test above. */
    static final class AtATerminal {

        public static void main(String[] args) throws Exception {
            CommandLine.unrecorded()
                    .visibleIn(VisibleTerminal.ofThisProcess(Path.of("/"), VisibleTerminal.Pace.NONE))
                    .run(Command.of("sh", "-c", "for i in 0 1 2; do [ -t $i ] && printf 'terminal-%s ' $i; done; echo"));
        }
    }
}
