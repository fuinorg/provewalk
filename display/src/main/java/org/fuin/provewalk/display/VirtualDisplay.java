package org.fuin.provewalk.display;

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
 * A screen that exists only in memory, with a window manager that lets the main window of a program fill it.
 *
 * @param server Program that provides the screen.
 * @param windowManager Program that arranges the windows.
 * @param recorder Program that records the screen.
 */
public record VirtualDisplay(String server, String windowManager, String recorder) {

    /** Uses the programs that must be installed. */
    public static final VirtualDisplay INSTALLED = new VirtualDisplay("Xvfb", "openbox", "ffmpeg");

    /** In a video of 1080 lines, the rest is for the explanation and the subtitles. So the screen is shown without scaling it. */
    private static final String SIZE = "1920x900";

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
    public String start(Processes processes, Path directory) throws IOException, InterruptedException {
        final Process screen = new ProcessBuilder(server, "-displayfd", "1", "-screen", "0", SIZE + "x24", "-nolisten", "tcp")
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

    /**
     * Records the screen with its pointer until the returned program is asked to end.
     *
     * @param file Is replaced. The time of its first picture is the time of the clock, in seconds since 1970.
     */
    public Process record(String display, Processes processes, Path directory, Path file) throws IOException {
        final ProcessBuilder builder = new ProcessBuilder(recorder, "-nostdin", "-v", "error", "-y",
                "-f", "x11grab", "-framerate", "25", "-video_size", SIZE, "-i", display,
                "-copyts", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "8", file.toString());
        builder.redirectErrorStream(true).redirectOutput(directory.resolve("recorder.log").toFile());
        useOnly(display, builder);
        final Process process = builder.start();
        processes.add(process);
        return process;
    }

    /** Saves a picture of the screen with its pointer as a PNG file, which is replaced. */
    public void picture(String display, Path file) throws IOException, InterruptedException {
        final ProcessBuilder builder = new ProcessBuilder(recorder, "-nostdin", "-v", "error", "-y",
                "-f", "x11grab", "-video_size", SIZE, "-i", display, "-frames:v", "1", file.toString());
        useOnly(display, builder);
        final int exitCode = builder.redirectErrorStream(true).redirectOutput(Redirect.DISCARD).start().waitFor();
        if (exitCode != 0) {
            throw new IOException(recorder + " ended with exit code " + exitCode + " and took no picture");
        }
    }

    /** No program of the run may open a window on the desktop of the person who started it. */
    public static void useOnly(String display, ProcessBuilder program) {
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
