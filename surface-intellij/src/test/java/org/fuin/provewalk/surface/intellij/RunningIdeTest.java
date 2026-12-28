package org.fuin.provewalk.surface.intellij;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.fuin.provewalk.core.Timeline;
import org.fuin.provewalk.display.Viewer;
import org.fuin.provewalk.display.VirtualDisplay;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Starts real processes that stand in for the IDE and its screen. The remote connection is real. */
class RunningIdeTest {

    private static final String OWN_SCREEN = "sun.awt.X11.XToolkit";

    @TempDir
    private Path directory;

    private final List<ProcessHandle> processes = new ArrayList<>();

    private final Timeline timeline = new Timeline() {
        @Override
        public void record(String event, Map<String, ?> details) {
            // Only the processes matter here.
        }

        @Override
        public void process(ProcessHandle process) {
            processes.add(process);
        }
    };

    @Test
    void answersAndLeavesNoProcessBehind() throws Exception {
        try (RunningIde ide = start(OWN_SCREEN, "")) {
            assertThat(processes).as("the screen, its window manager, and the IDE").hasSize(3)
                    .allMatch(ProcessHandle::isAlive);
            assertThat(ide.dialogs()).as("read through the remote connection").extracting(Dialog::title)
                    .containsExactly("Sure?");
        }

        assertThat(processes).as("processes of the IDE").noneMatch(ProcessHandle::isAlive);
    }

    @Test
    void doesNotFindAControlThatDisappearsWhileItIsRead() throws Exception {
        try (RunningIde ide = start(OWN_SCREEN, "")) {
            assertThat(ide.controls("ok")).as("the dialog closed between two calls").isEmpty();
        }
    }

    @Test
    void recordsItsScreenAndEndsTheRecordingProperly() throws Exception {
        final Path file = directory.resolve("screen.mkv");

        start(OWN_SCREEN, "", Viewer.of(System.out, file, Duration.ZERO, Duration.ZERO)).close();

        assertThat(file).as("the recorder was asked to end").content().isEqualTo("recorded\n");
        assertThat(processes).as("the recorder is one of them").hasSize(4).noneMatch(ProcessHandle::isAlive);
    }

    @Test
    @Timeout(120)
    void leavesNothingBehindWhenOpeningAFileIsInterrupted() throws Exception {
        final Path started = directory.resolve("opening");
        final Path launcher = script("bin/idea", "if [ \"$1\" = --line ]; then\n  sleep 300 &\n  echo $$ $! > '" + started
                + ".new'\n  mv '" + started + ".new' '" + started + "'\n  wait\nfi\n" + standIn(OWN_SCREEN, ""));

        try (RunningIde ide = start(launcher, Viewer.NOBODY)) {
            final Thread person = new Thread(() -> {
                try {
                    ide.open(directory.resolve("Example.java"), 3);
                } catch (IOException | IdeFailedException | InterruptedException ex) {
                    // The interruption is what is tested.
                }
            });
            person.start();
            while (Files.notExists(started)) {
                Thread.sleep(50);
            }
            final List<ProcessHandle> opening = Stream.of(Files.readString(started).strip().split(" "))
                    .flatMap(pid -> ProcessHandle.of(Long.parseLong(pid)).stream()).toList();
            assertThat(opening).as("the command and what it started").hasSize(2);

            person.interrupt();
            person.join();

            final long end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (opening.stream().anyMatch(ProcessHandle::isAlive) && System.nanoTime() < end) {
                Thread.sleep(50);
            }
            assertThat(opening).as("while the IDE is still open").noneMatch(ProcessHandle::isAlive);
        }
    }

    @Test
    void stopsAnIdeThatDoesNotEnd() throws Exception {
        final RunningIde ide = start(OWN_SCREEN, "stuck");

        assertThatThrownBy(ide::close).as("it is said").isInstanceOf(IOException.class)
                .hasMessageContaining("a question is open");

        assertThat(processes).as("processes of the IDE").noneMatch(ProcessHandle::isAlive);
    }

    @Test
    void refusesAnIdeThatShowsItsWindowsElsewhere() {
        assertThatThrownBy(() -> start("sun.awt.wl.WLToolkit", "")).as("a window on the person's desktop")
                .isInstanceOf(IdeFailedException.class).hasMessageContaining("sun.awt.wl.WLToolkit");

        assertThat(processes).as("processes of the IDE").hasSize(3).noneMatch(ProcessHandle::isAlive);
    }

    @Test
    void saysThatTheIdeEndedAtItsStart() {
        assertThatThrownBy(() -> start(script("bin/idea", "exit 7"), Viewer.NOBODY)).as("the exit code")
                .isInstanceOf(IdeFailedException.class).hasMessageContaining("exit code 7");

        assertThat(processes).as("processes of the IDE").hasSize(3).noneMatch(ProcessHandle::isAlive);
    }

    @Test
    void findsOnlyDialogsThatWaitForAPerson() throws Exception {
        final String dialog = "<div class='%s' classhierarchy='javax.swing.JDialog -> java.awt.Dialog' visible='%s' title='%s'>"
                + "<div name='ok' visible_text='OK'/><div class='JButton' accessiblename='Merge'/></div>";
        final String components = "<html><div class='IdeFrameImpl' classhierarchy='java.awt.Frame' visible='true'>"
                + dialog.formatted("MyDialog", "true", "Approve") + dialog.formatted("MyDialog", "false", "Hidden")
                + dialog.formatted("Splash", "true", "splash") + "</div></html>";

        assertThat(RunningIde.dialogs(components.replace("->", "-&gt;"))).as("neither hidden ones nor the splash screen")
                .containsExactly(new Dialog("Approve", Set.of("ok", "JButton", "Merge"), List.of("OK")));
    }

    private RunningIde start(String toolkit, String behavior) throws Exception {
        return start(toolkit, behavior, Viewer.NOBODY);
    }

    private RunningIde start(String toolkit, String behavior, Viewer viewer) throws Exception {
        return start(script("bin/idea", standIn(toolkit, behavior)), viewer);
    }

    private static String standIn(String toolkit, String behavior) {
        final String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        return "exec '" + java + "' @\"$IDEA_VM_OPTIONS\" -cp '" + System.getProperty("java.class.path") + "' "
                + StandInIde.class.getName() + " " + toolkit + " '" + behavior + "'";
    }

    private RunningIde start(Path launcher, Viewer viewer) throws Exception {
        final Path home = launcher.getParent().getParent();
        Files.writeString(home.resolve("bin/idea64.vmoptions"), "-Xmx64m\n");
        Files.createDirectories(home.resolve("lib"));
        protocol(home.resolve("plugins/performanceTesting/lib/performanceTesting.jar"));
        final Path screen = script("bin/screen", "echo 7\nexec sleep 300");
        final Path windows = script("bin/windows", "exec sleep 300");
        // The last argument of the recorder is its file.
        final Path recorder = script("bin/recorder", """
                for file; do :; done
                trap 'echo recorded > "$file"; exit 0' TERM
                echo begun > "$file"
                while :; do sleep 0.1; done""");
        return RunningIde.start(new IdeInstallation(home), List.of(), Map.of(), directory, directory.resolve("profile"), timeline,
                viewer, new VirtualDisplay(screen.toString(), windows.toString(), recorder.toString()));
    }

    /** The classes that travel, as an installed IDE has them. */
    private static void protocol(Path jar) throws Exception {
        Files.createDirectories(jar.getParent());
        final Path classes = Path.of(StandInIde.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out);
                Stream<Path> files = Files.walk(classes.resolve("com/intellij/driver/model"))) {
            for (final Path file : files.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new ZipEntry(classes.relativize(file).toString()));
                Files.copy(file, zip);
            }
        }
    }

    private Path script(String name, String content) throws IOException {
        final Path file = directory.resolve("installation").resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "#!/bin/sh\n" + content + "\n");
        assertThat(file.toFile().setExecutable(true)).as("it can be started").isTrue();
        return file;
    }
}
