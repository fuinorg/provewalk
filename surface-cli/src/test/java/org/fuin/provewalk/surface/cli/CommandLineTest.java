package org.fuin.provewalk.surface.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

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
    void passesDirectoryAndWordsUnchangedAndNoInput() throws Exception {
        final CommandResult result = commandLine.run(
                Command.of("sh", "-c", "cat; pwd; echo \"$1\"; echo problem >&2; exit 3").with("sh", "a  $b")
                        .in(directory.toRealPath()));

        assertThat(result.exitCode()).as("the exit code of the command").isEqualTo(3);
        assertThat(result.out()).as("no input, the directory, and the word with its spaces")
                .isEqualTo(directory.toRealPath() + "\na  $b\n");
        assertThat(result.err()).as("standard error on its own").isEqualTo("problem\n");
        assertThatThrownBy(result::orThrow).as("the message helps without the output at hand")
                .isInstanceOf(CommandFailedException.class)
                .hasMessageContaining("exit code 3").hasMessageContaining("problem");
    }

    @Test
    void endsACommandAndItsChildrenAfterTheLimit() throws Exception {
        final Path pid = directory.resolve("pid");

        assertThatThrownBy(() -> commandLine.run(
                Command.of("sh", "-c", "echo started; sleep 60 & echo $! > " + pid + "; wait")
                        .within(Duration.ofMillis(500)))).as("the message has what was written until then")
                .isInstanceOf(CommandFailedException.class)
                .hasMessageContaining("did not end within").hasMessageContaining("started");

        final long child = Long.parseLong(Files.readString(pid).strip());
        for (int i = 0; i < 50 && ProcessHandle.of(child).isPresent(); i++) {
            Thread.sleep(100);
        }
        assertThat(ProcessHandle.of(child)).as("the child must not outlive the command").isEmpty();
    }

    @Test
    void handsInWhatACommandWroteUntilItFailed() throws Exception {
        final TerminalText terminal = new TerminalText();

        CommandLine.recordedIn(terminal).run(Command.of("sh", "-c", "echo step; echo '\033[31mproblem' >&2; exit 3"));

        assertThat(terminal.text()).as("both outputs, without colors").endsWith("\nstep\nproblem\n");
    }

    @Test
    void handsInARedrawnLineOnlyAsItWasLeft() throws Exception {
        final TerminalText terminal = new TerminalText();

        CommandLine.recordedIn(terminal).run(Command.of("printf", "the reason\\n0 %%\\r50 %%\\r100 %%\\r\\n"
                + "\\0337\\033[24;0fProgress: 7 %%\\0338next\\r\\n\\033[5;1Habove\\r\\033[6;1Hbelow\\n"));

        assertThat(terminal.text()).as("each line as it was drawn last")
                .endsWith("\nthe reason\n100 %\nnext\n\nabove\nbelow\n");
    }

    @Test
    void readsAVeryLongLineQuickly() {
        final String line = "x".repeat(2_000_000) + "\u001b7".repeat(100_000);

        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(20), () -> Typescript.drawnLast(line))).as("nothing was drawn again")
                .startsWith("xxx").hasSizeGreaterThanOrEqualTo(2_000_000);
    }

    @Test
    void handsInWhatACommandWroteUntilItsLimit() {
        final TerminalText terminal = new TerminalText();

        assertThatThrownBy(() -> CommandLine.recordedIn(terminal)
                .run(Command.of("sh", "-c", "echo started; sleep 60").within(Duration.ofMillis(500))))
                .as("the limit").isInstanceOf(CommandFailedException.class);

        assertThat(terminal.text()).as("the output so far").endsWith("\nstarted\n");
    }

    @Test
    void doesNotWaitForABackgroundProcessThatKeepsTheOutputOpen() throws Exception {
        final CommandResult result =
                commandLine.run(Command.of("sh", "-c", "sleep 5 & echo done").within(Duration.ofSeconds(4)));

        assertThat(result.out()).as("the command itself has ended").isEqualTo("done\n");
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

        assertThat(result.exitCode()).as("the exit code of the command").isEqualTo(3);
        assertThat(result.out()).as("both answers arrived").contains("got yes and Ada");
        assertThat(events).as("what was typed, in order").containsExactly(
                "command null", "process null", "answer yes", "answer Ada", "command-ended null");
    }

    @Test
    void neverRecordsASecretAnswer() throws Exception {
        final List<String> events = new ArrayList<>();
        final Command command = Command.shell("printf 'Password: '; read -rs p; [ \"$p\" = hush ] && echo right | cat")
                .answeringSecretly("Password:", "hush");

        final CommandResult result =
                CommandLine.recordedIn((event, details) -> events.add(event + details)).run(command);

        assertThat(result.out()).as("the program got the secret and the output does not show it")
                .contains("right").doesNotContain("hush");
        assertThat(events).as("the timeline").filteredOn(event -> event.startsWith("answer")).singleElement().asString()
                .contains("(secret)").doesNotContain("hush");
        assertThat(command.answers()).as("what a log would show of the command").asString().doesNotContain("hush");
    }

    @Test
    void saysThatAQuestionDidNotAppear() {
        assertThatThrownBy(() -> commandLine.run(Command.of("echo", "nothing to ask").answering("Sure?", "y"))).as("the command ended without asking")
                .isInstanceOf(CommandFailedException.class).hasMessageContaining("ended with exit code 0")
                .hasMessageContaining("\"Sure?\"").hasMessageContaining("nothing to ask");
        assertThatThrownBy(() -> commandLine.run(
                Command.of("sleep", "60").answering("Sure?", "y").within(Duration.ofMillis(500)))).as("the command never asked")
                .isInstanceOf(CommandFailedException.class).hasMessageContaining("is still running");
    }

    @Test
    void recordsCommandsInTheTimeline() throws Exception {
        final List<String> events = new ArrayList<>();

        CommandLine.recordedIn((event, details) -> events.add(event + " " + details)).run(Command.of("echo", "hi"));

        assertThat(events).as("start, process, and end").hasSize(3);
        assertThat(events.get(0)).as("the words as they are").isEqualTo("command {command=[echo, hi]}");
        assertThat(events.get(1)).as("which process it was").startsWith("process {").contains("pid=");
        assertThat(events.get(2)).as("how it ended").isEqualTo("command-ended {exitCode=0}");
    }

    @Test
    void commandReadsAsAPersonWouldTypeIt() {
        assertThat(Command.of("git", "commit", "-m", "Say hello")).as("a word with a space")
                .hasToString("git commit -m 'Say hello'");
        assertThat(Command.of("echo", "it's", "")).as("a word with a quote, and an empty one")
                .hasToString("echo \"it's\" ''");
        assertThat(Command.shell("echo a | cat > 'my file'")).as("a shell line as it was written")
                .hasToString("echo a | cat > 'my file'");
        assertThat(Command.of("echo", "it's $5")).as("a word that double quotes would change")
                .hasToString("echo 'it'\\''s $5'");
    }

    @Test
    void missingProgramIsNotAnExitCode() {
        assertThatThrownBy(() -> commandLine.run(Command.of("no-such-program-provewalk"))).as("nothing could be started")
                .isInstanceOf(IOException.class);
    }
}
