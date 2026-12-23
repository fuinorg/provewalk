package org.fuin.provewalk.surface.intellij;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.jspecify.annotations.Nullable;

/**
 * A screen that exists only in memory, with a window manager that lets the IDE fill it.
 *
 * @param server Program that provides the screen.
 * @param windowManager Program that arranges the windows.
 */
record VirtualDisplay(String server, String windowManager) {

    /** Uses the programs that must be installed. */
    static final VirtualDisplay INSTALLED = new VirtualDisplay("Xvfb", "openbox");

    private static final String SIZE = "1920x1080x24";

    private static final long LIMIT_SECONDS = 10;

    /** Without decoration, a maximized window begins at the corner of the screen. Dialogs keep their size and frame. */
    private static final String WINDOWS = """
            <?xml version="1.0" encoding="UTF-8"?>
            <openbox_config xmlns="http://openbox.org/3.4/rc">
              <applications>
                <application type="normal">
                  <decor>no</decor>
                  <maximized>yes</maximized>
                </application>
              </applications>
            </openbox_config>
            """;

    /**
     * Starts the screen.
     *
     * @param directory Receives the settings and logs of its programs.
     * @return Its name, such as {@code :99}.
     */
    String start(Processes processes, Path directory) throws IOException, InterruptedException {
        final Process screen = new ProcessBuilder(server, "-displayfd", "1", "-screen", "0", SIZE, "-nolisten", "tcp")
                .redirectError(directory.resolve("xvfb.log").toFile()).start();
        processes.add(screen);
        final String display = ":" + number(screen);
        final Path settings = Files.writeString(directory.resolve("openbox.xml"), WINDOWS);
        final Path log = directory.resolve("openbox.log");
        final ProcessBuilder manager = new ProcessBuilder(windowManager, "--sm-disable", "--config-file",
                settings.toString()).redirectErrorStream(true).redirectOutput(Redirect.to(log.toFile()));
        useOnly(display, manager);
        processes.add(manager.start());
        return display;
    }

    /** No program of the run may open a window on the desktop of the person who started it. */
    static void useOnly(String display, ProcessBuilder program) {
        program.environment().put("DISPLAY", display);
        program.environment().put("GDK_BACKEND", "x11");
        program.environment().remove("WAYLAND_DISPLAY");
    }

    /** The server chooses a free number and writes it once it can be used. */
    private int number(Process screen) throws IOException, InterruptedException {
        final CompletableFuture<@Nullable String> line = CompletableFuture.supplyAsync(() -> {
            try {
                return new BufferedReader(new InputStreamReader(screen.getInputStream(), StandardCharsets.UTF_8)).readLine();
            } catch (IOException ex) {
                return null;
            }
        });
        try {
            final String number = line.get(LIMIT_SECONDS, TimeUnit.SECONDS);
            if (number != null) {
                return Integer.parseInt(number.strip());
            }
        } catch (TimeoutException | ExecutionException ex) {
            throw new IOException(server + " did not name its display within " + LIMIT_SECONDS + " s", ex);
        }
        throw new IOException(server + " ended without a display");
    }
}
