package org.fuin.provewalk.surface.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CommandLineTest {

    @TempDir
    private Path directory;

    private final CommandLine commandLine = CommandLine.unrecorded();

    @Test
    void passesInputDirectoryAndWordsUnchanged() throws Exception {
        final CommandResult result = commandLine.run(
                Command.of("sh", "-c", "cat; pwd; echo \"$1\"; echo problem >&2; exit 3", "sh", "a  $b")
                        .in(directory.toRealPath()).reading("from input\n"));

        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.out()).isEqualTo("from input\n" + directory.toRealPath() + "\na  $b\n");
        assertThat(result.err()).isEqualTo("problem\n");
        assertThatThrownBy(result::orThrow).isInstanceOf(CommandFailedException.class)
                .hasMessageContaining("exit code 3").hasMessageContaining("problem");
    }

    @Test
    void endsACommandAndItsChildrenAfterTheLimit() throws Exception {
        final Path pid = directory.resolve("pid");

        assertThatThrownBy(() -> commandLine.run(
                Command.of("sh", "-c", "echo started; sleep 60 & echo $! > " + pid + "; wait")
                        .within(Duration.ofMillis(500))))
                .isInstanceOf(CommandFailedException.class)
                .hasMessageContaining("did not end within").hasMessageContaining("started");

        final long child = Long.parseLong(Files.readString(pid).strip());
        for (int i = 0; i < 50 && ProcessHandle.of(child).isPresent(); i++) {
            Thread.sleep(100);
        }
        assertThat(ProcessHandle.of(child)).isEmpty();
    }

    @Test
    void doesNotWaitForABackgroundProcessThatKeepsTheOutputOpen() throws Exception {
        final CommandResult result =
                commandLine.run(Command.of("sh", "-c", "sleep 5 & echo done").within(Duration.ofSeconds(4)));

        assertThat(result.out()).isEqualTo("done\n");
    }

    @Test
    void answersQuestionsThatAreOnlyAskedAtATerminal() throws Exception {
        final List<String> events = new ArrayList<>();
        // The question is colored and broken into two lines, as in a narrow terminal.
        final String asking = "[ -t 0 ] && [ -t 1 ] || exit 9; printf 'Really \033[1mdo\033[0m\\r\\n it? '; read a; "
                + "printf 'Really do it? Name: '; read b; echo \"got $a and $b\"; exit 3";

        final CommandResult result = CommandLine.recordedIn((event, details) -> events.add(event + " " + details.get("answer")))
                .run(Command.of("sh", "-c", asking).in(directory.toRealPath())
                        .answering("Really do it?", "yes").answering("Name:", "Ada"));

        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.out()).contains("got yes and Ada");
        assertThat(events).containsExactly(
                "command null", "process null", "answer yes", "answer Ada", "command-ended null");
    }

    @Test
    void neverRecordsASecretAnswer() throws Exception {
        final List<String> events = new ArrayList<>();
        final Command command = Command.shell("printf 'Password: '; read -rs p; [ \"$p\" = hush ] && echo right | cat")
                .answeringSecretly("Password:", "hush");

        final CommandResult result =
                CommandLine.recordedIn((event, details) -> events.add(event + details)).run(command);

        assertThat(result.out()).contains("right").doesNotContain("hush");
        assertThat(events).filteredOn(event -> event.startsWith("answer")).singleElement().asString()
                .contains("(secret)").doesNotContain("hush");
        assertThat(command.answers()).asString().doesNotContain("hush");
    }

    @Test
    void saysThatAQuestionDidNotAppear() {
        assertThatThrownBy(() -> commandLine.run(Command.of("echo", "nothing to ask").answering("Sure?", "y")))
                .isInstanceOf(CommandFailedException.class).hasMessageContaining("ended with exit code 0")
                .hasMessageContaining("\"Sure?\"").hasMessageContaining("nothing to ask");
        assertThatThrownBy(() -> commandLine.run(
                Command.of("sleep", "60").answering("Sure?", "y").within(Duration.ofMillis(500))))
                .isInstanceOf(CommandFailedException.class).hasMessageContaining("is still running");
    }

    @Test
    void recordsCommandsInTheTimeline() throws Exception {
        final List<String> events = new ArrayList<>();

        CommandLine.recordedIn((event, details) -> events.add(event + " " + details)).run(Command.of("echo", "hi"));

        assertThat(events).hasSize(3);
        assertThat(events.get(0)).isEqualTo("command {command=[echo, hi]}");
        assertThat(events.get(1)).startsWith("process {").contains("pid=");
        assertThat(events.get(2)).isEqualTo("command-ended {exitCode=0}");
    }

    @Test
    void commandReadsAsAPersonWouldTypeIt() {
        assertThat(Command.of("git", "commit", "-m", "Say hello")).hasToString("git commit -m 'Say hello'");
        assertThat(Command.of("echo", "it's", "")).hasToString("echo \"it's\" ''");
        assertThat(Command.shell("echo a | cat > 'my file'")).hasToString("echo a | cat > 'my file'");
        assertThat(Command.of("echo", "it's $5")).hasToString("echo 'it'\\''s $5'");
    }

    @Test
    void missingProgramIsNotAnExitCode() {
        assertThatThrownBy(() -> commandLine.run(Command.of("no-such-program-provewalk")))
                .isInstanceOf(IOException.class);
    }
}
