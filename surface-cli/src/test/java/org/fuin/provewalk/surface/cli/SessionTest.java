package org.fuin.provewalk.surface.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SessionTest {

    /** Reads single keys like a full-screen program and moves the cursor instead of writing spaces. */
    private static final String PROGRAM = "stty raw -echo; printf 'Ready\\033[1Cnow'; text=; while :; do "
            + "key=$(dd bs=1 count=1 2>/dev/null | od -An -tu1 | tr -d ' '); case $key in "
            + "13) printf 'said:%s;' \"$text\"; text= ;; 10) text=\"$text<newline>\" ;; 3) printf 'left'; exit 7 ;; "
            + "*) text=\"$text $key\" ;; esac; done";

    @Test
    void personWorksWithAProgramOverSeveralSteps() throws Exception {
        final List<String> events = new ArrayList<>();
        final CommandLine commandLine = CommandLine.recordedIn((event, details) -> events.add(event));

        try (Session session = commandLine.open(Command.of("sh", "-c", PROGRAM).within(Duration.ofSeconds(20)))) {
            session.await("Ready now");
            session.awaitQuiet(Duration.ofMillis(300));
            session.type("ab");
            session.await("said: 97 98;");
            session.type("c");
            session.await("said: 99;");
            assertThat(session.isOpen()).as("the program waits for more").isTrue();
            session.press(Session.CTRL_C);
            final CommandResult result = session.end();

            assertThat(result.exitCode()).as("the exit code of the program").isEqualTo(7);
            assertThat(result.out()).as("what it wrote last").contains("left");
        }
        assertThat(events).as("what the person did, in order")
                .containsExactly("command", "process", "typed", "typed", "command-ended");
    }

    @Test
    void programThatHasNotWrittenAnythingIsNotAtRest() throws Exception {
        try (Session session = CommandLine.unrecorded()
                .open(Command.of("sh", "-c", "sleep 1; echo there; sleep 30").within(Duration.ofSeconds(20)))) {
            final long begin = System.nanoTime();
            session.awaitQuiet(Duration.ofMillis(200));

            assertThat(Duration.ofNanos(System.nanoTime() - begin)).as("the wait until the program has written and rested")
                    .isGreaterThan(Duration.ofSeconds(1));
        }
    }

    @Test
    void handsInTheTextOfTheTerminalWithoutATypedSecret() throws Exception {
        final TerminalText terminal = new TerminalText();
        // This program has the fault that it shows the secret.
        final Command command = Command.of("sh", "-c", "printf '\\033[1mSecret?\\033[0m '; read a; echo \"got $a\"; exit 3")
                .answeringSecretly("Secret?", "made-up-word");

        CommandLine.recordedIn(terminal).run(command);

        assertThat(terminal.text()).as("what a person could read").startsWith("$ sh -c").contains("Secret? ", "got (secret)")
                .doesNotContain("made-up-word").doesNotContain("\u001b", "\r");
    }

    @Test
    void hidesASecretThatIsDrawnInPieces() throws Exception {
        final TerminalText terminal = new TerminalText();
        final CommandLine commandLine = CommandLine.recordedIn(terminal);
        commandLine.run(Command.of("sh", "-c", "printf 'Secret? '; stty -echo; read a").answeringSecretly("Secret?", "made-up-word"));

        commandLine.run(Command.of("printf", "made-\\rup-word\\n"));

        assertThat(terminal.text()).as("no piece of it is left").endsWith("\n(secret)\n");
    }

    @Test
    void hidesASecretThatALaterCommandShows() throws Exception {
        final TerminalText terminal = new TerminalText();
        final CommandLine commandLine = CommandLine.recordedIn(terminal);
        commandLine.run(Command.of("sh", "-c", "printf 'Secret? '; stty -echo; read a").answeringSecretly("Secret?", "made-up-word"));

        commandLine.run(Command.of("sh", "-c", "echo made-up-; echo made-up-word | cat"));

        assertThat(terminal.text()).as("what the later command showed").endsWith("made-up-\n(secret)\n");
    }

    @Test
    void theTerminalUsedLastCountsAlsoWhenAnotherIsStillOpen() throws Exception {
        final TerminalText terminal = new TerminalText();
        final CommandLine commandLine = CommandLine.recordedIn(terminal);
        final Session session = commandLine.open(Command.of("sh", "-c", "echo up; read a; echo \"got $a\"; sleep 30"));
        session.await("up");
        assertThat(terminal.text()).as("a program that is still open").endsWith("up\n");

        commandLine.run(Command.of("echo", "later"));
        assertThat(terminal.text()).as("the later command").endsWith("\nlater\n");
        session.type("back");
        session.await("got back");
        session.close();

        assertThat(terminal.text()).as("back at the first one, which is closed by now").endsWith("got back\n");
    }

    @Test
    void doesNotFindATextASecondTime() throws Exception {
        try (Session session = CommandLine.unrecorded()
                .open(Command.of("sh", "-c", "echo once; sleep 30").within(Duration.ofMillis(700)))) {
            session.await("once");

            assertThatThrownBy(() -> session.await("once")).as("a text counts only once")
                    .isInstanceOf(CommandFailedException.class)
                    .hasMessageContaining("is still running");
        }
    }

    @Test
    void closingEndsTheProgram(@TempDir Path directory) throws Exception {
        final Path pid = directory.resolve("pid");
        final Session session = CommandLine.unrecorded()
                .open(Command.of("sh", "-c", "echo $$ > " + pid + "; echo up; sleep 60"));
        session.await("up");
        session.close();

        assertThat(session.isOpen()).as("closed as soon as close() returns").isFalse();
        final long program = Long.parseLong(Files.readString(pid).strip());
        for (int i = 0; i < 50 && ProcessHandle.of(program).isPresent(); i++) {
            Thread.sleep(100);
        }
        assertThat(ProcessHandle.of(program)).as("the program must not outlive the session").isEmpty();
    }
}
