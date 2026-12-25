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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Starts real processes that stand in for the app and the programs of its session. */
class RunningAppTest {

    @TempDir
    private Path directory;

    private Path places;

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

    @BeforeEach
    void library() throws IOException {
        // An empty preload is refused by the loader with a warning only.
        places = Files.createFile(directory.resolve("places.so"));
    }

    @Test
    void readsTheAppInASessionOfItsOwnAndLeavesNoProcessBehind() throws Exception {
        try (RunningApp app = start("env > '" + directory + "/environment'; exec sleep 300", Viewer.NOBODY)) {
            assertThat(app.elements()).as("what the reader answers").containsExactly(new Element("button", "Start", "",
                    new Rectangle(1, 2, 3, 4), Set.of("focused")));
            app.pointAt(new Point(5, 6));
            app.type("a secret");
        }

        assertThat(directory.resolve("environment")).as("neither the person's screen nor their session").content()
                .contains("DISPLAY=:7\n", "DBUS_SESSION_BUS_ADDRESS=unix:own\n").doesNotContain("WAYLAND_DISPLAY");
        assertThat(directory.resolve("hand")).as("typed text stays out of the list of processes").content()
                .contains("mousemove 5 6").contains("type --delay 40 --file -").doesNotContain("secret");
        assertThat(processes).as("screen, window manager, bus, keyring, app, and reader").hasSize(6)
                .noneMatch(ProcessHandle::isAlive);
    }

    @Test
    void recordsItsScreenAndEndsTheRecordingProperly() throws Exception {
        final Path file = directory.resolve("screen.mkv");

        start("exec sleep 300", Viewer.of(System.out, file, Duration.ZERO, Duration.ZERO)).close();

        assertThat(file).as("the recorder was asked to end").content().isEqualTo("recorded\n");
        assertThat(processes).as("the recorder is one of them").hasSize(7).noneMatch(ProcessHandle::isAlive);
    }

    @Test
    void saysThatTheAppEnded() throws Exception {
        try (RunningApp app = start("exit 7", Viewer.NOBODY)) {
            processes.get(4).onExit().get();

            assertThatThrownBy(app::elements).as("the exit code").isInstanceOf(AppFailedException.class)
                    .hasMessageContaining("exit code 7");
        }
    }

    @Test
    void refusesToStartWithoutTheLibrary() throws Exception {
        Files.delete(places);

        assertThatThrownBy(() -> start("exec sleep 300", Viewer.NOBODY)).as("the app would stand still")
                .isInstanceOf(IOException.class).hasMessageContaining("places.so");
        assertThat(processes).as("nothing was started").isEmpty();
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
                script("bus-control", "exit 0"), script("python", """
                        while read -r question; do
                          echo '{"elements": [{"role": "button", "label": "Start", "value": "", "bounds": [1, 2, 3, 4], \
                        "states": ["focused"]}]}'
                        done"""),
                script("hand", "echo \"$@\" >> '" + directory + "/hand'; cat > /dev/null"));
        return RunningApp.start(List.of(script("app", app)), places, directory.resolve("session"), timeline, viewer, programs);
    }

    private String script(String name, String content) throws IOException {
        final Path file = directory.resolve("bin").resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "#!/bin/sh\n" + content + "\n");
        assertThat(file.toFile().setExecutable(true)).as("it can be started").isTrue();
        return file.toString();
    }
}
