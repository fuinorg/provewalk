package org.fuin.provewalk.surface.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Point;
import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.fuin.provewalk.core.Timeline;
import org.fuin.provewalk.display.Viewer;
import org.fuin.provewalk.display.VirtualDisplay;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Starts real processes that stand in for the app and the programs of its session. */
class RunningAppTest {

    @TempDir
    private Path directory;

    private boolean closed;

    /** What the program for the clipboard does, or empty for one that works. */
    private String clipboard = "";

    private Duration limit = Duration.ofSeconds(20);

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
    void readsTheAppInASessionOfItsOwnAndLeavesNoProcessBehind() throws Exception {
        try (RunningApp app = start("env > '" + directory + "/environment'; exec sleep 300", Viewer.NOBODY)) {
            assertThat(app.elements()).as("what the source answers").containsExactly(new Element("button", "Start", "",
                    new Rectangle(1, 2, 3, 4), Set.of("focused")));
            app.pointAt(new Point(5, 6));
            app.type("a secret");
        }

        assertThat(closed).as("the connection to the bus is gone too").isTrue();
        assertThat(directory.resolve("environment")).as("neither the person's screen nor their session").content()
                .contains("DISPLAY=:7\n", "DBUS_SESSION_BUS_ADDRESS=unix:own\n").doesNotContain("WAYLAND_DISPLAY");
        assertThat(directory.resolve("hand")).as("typed text stays out of the list of processes").content()
                .contains("mousemove 5 6").contains("type --delay 100 --file -").doesNotContain("secret");
        assertThat(processes).as("screen, window manager, bus, keyring, and app").hasSize(5)
                .noneMatch(ProcessHandle::isAlive);
    }

    @Test
    void pastesThroughTheClipboardOfTheSession() throws Exception {
        try (RunningApp app = start("exec sleep 300", Viewer.NOBODY)) {
            app.paste("10.1.2.3");
            app.turnWheel(-3);
        }

        assertThat(directory.resolve("clipboard")).as("what is pasted").content().isEqualTo("10.1.2.3");
        assertThat(directory.resolve("clipboard-call")).as("the text stays out of the list of processes").content()
                .doesNotContain("10.1");
        assertThat(directory.resolve("hand")).as("the key that pastes, and the wheel").content()
                .contains("key ctrl+v").contains("click --repeat 3 --delay 50 4");
    }

    @Test
    @Timeout(60)
    void stopsAProgramThatDoesNotEnd() throws Exception {
        clipboard = "echo $$ > '" + directory + "/clipboard-process'\nexec sleep 300";
        limit = Duration.ofSeconds(2);

        try (RunningApp app = start("exec sleep 300", Viewer.NOBODY)) {
            assertThatThrownBy(() -> app.paste("10.1.2.3")).as("the run would stand still").isInstanceOf(IOException.class)
                    .hasMessageContaining("clipboard did not end within 2 s").hasMessageNotContaining("10.1");
        }

        final long process = Long.parseLong(Files.readString(directory.resolve("clipboard-process")).strip());
        assertThat(ProcessHandle.of(process).filter(ProcessHandle::isAlive)).as("it was ended").isEmpty();
    }

    @Test
    void recordsItsScreenAndEndsTheRecordingProperly() throws Exception {
        final Path file = directory.resolve("screen.mkv");

        start("exec sleep 300", Viewer.of(System.out, file, Duration.ZERO, Duration.ZERO)).close();

        assertThat(file).as("the recorder was asked to end").content().isEqualTo("recorded\n");
        assertThat(processes).as("the recorder is one of them").hasSize(6).noneMatch(ProcessHandle::isAlive);
    }

    @Test
    void saysThatTheAppEnded() throws Exception {
        try (RunningApp app = start("exit 7", Viewer.NOBODY)) {
            processes.get(4).onExit().get();

            assertThatThrownBy(app::elements).as("the exit code").isInstanceOf(AppFailedException.class)
                    .hasMessageContaining("exit code 7");
        }
    }

    private RunningApp start(String app, Viewer viewer) throws Exception {
        // The last argument of the recorder is its file.
        final String recorder = script("recorder", """
                for file; do :; done
                trap 'echo recorded > "$file"; exit 0' TERM
                echo begun > "$file"
                while :; do sleep 0.1; done""");
        final Programs programs = new Programs(
                new VirtualDisplay(script("screen", "echo 7\nexec sleep 300"), script("windows", "exec sleep 300"), recorder),
                script("bus", "echo unix:own\nexec sleep 300"), script("keyring", "cat > /dev/null\nexec sleep 300"),
                script("bus-control", "exit 0"), script("hand", "echo \"$@\" >> '" + directory + "/hand'; cat > /dev/null"),
                script("clipboard", clipboard.isEmpty() ? "echo \"$@\" > '" + directory + "/clipboard-call'; cat > '"
                        + directory + "/clipboard'" : clipboard), limit);
        return RunningApp.start(List.of(script("app", app)), directory.resolve("session"), timeline, viewer, programs, this::open);
    }

    private ElementSource open(String bus, ProcessHandle app) {
        assertThat(bus).as("the session of the app").isEqualTo("unix:own");
        assertThat(processes).as("the app has been started").contains(app);
        return new ElementSource() {
            @Override
            public List<Element> elements() {
                return List.of(new Element("button", "Start", "", new Rectangle(1, 2, 3, 4), Set.of("focused")));
            }

            @Override
            public void close() {
                closed = true;
            }
        };
    }

    private String script(String name, String content) throws IOException {
        final Path file = directory.resolve("bin").resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "#!/bin/sh\n" + content + "\n");
        assertThat(file.toFile().setExecutable(true)).as("it can be started").isTrue();
        return file.toString();
    }
}
