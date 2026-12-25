package org.fuin.provewalk.surface.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.Point;
import java.awt.Rectangle;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.fuin.provewalk.core.Timeline;
import org.fuin.provewalk.display.Processes;
import org.fuin.provewalk.display.Viewer;
import org.fuin.provewalk.display.VirtualDisplay;
import org.jspecify.annotations.Nullable;

/**
 * A real app, built with Flutter for Linux, in a session and on a screen of its own. It is the app as it is shipped: what
 * it shows is read from what it tells screen readers.
 */
public final class RunningApp implements AppUi {

    private static final String READER = "elements.py";

    private static final Duration ANSWER_LIMIT = Duration.ofSeconds(20);

    private static final Duration END_LIMIT = Duration.ofSeconds(10);

    /** Opens only the empty keyring of this session. */
    private static final String KEYRING_PASSWORD = "provewalk";

    /** Between two typed characters. */
    private static final int KEY_MILLIS = 40;

    private static final int POINTER_STEPS = 25;

    private static final double POINTER_STEP_SECONDS = 0.016;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Processes processes;

    private final Programs programs;

    private final String display;

    private final Path log;

    private final Process process;

    private final Optional<Process> recorder;

    private final Process reader;

    private final BufferedReader answers;

    private Point pointer = new Point(0, 0);

    private RunningApp(Processes processes, Programs programs, String display, Path directory, Process process,
            Optional<Process> recorder, Process reader) {
        this.processes = processes;
        this.programs = programs;
        this.display = display;
        this.log = directory.resolve("app.log");
        this.process = process;
        this.recorder = recorder;
        this.reader = reader;
        this.answers = new BufferedReader(new InputStreamReader(reader.getInputStream(), StandardCharsets.UTF_8));
    }

    /** Programs that must be installed besides the app. */
    public static List<String> programs() {
        return Programs.INSTALLED.names();
    }

    /**
     * Starts an app. It may not show anything yet.
     *
     * @param command The app with its arguments.
     * @param places The library made from {@code atk-place.c}. Without it, a Flutter window stands still when it is asked
     *        where something is.
     * @param directory Receives the keyring and logs. It is created if needed and stays for diagnosis.
     * @param timeline Records the processes, so that a run is not resumed while one of them is alive.
     * @param viewer Who watches.
     */
    public static RunningApp start(List<String> command, Path places, Path directory, Timeline timeline, Viewer viewer)
            throws IOException, InterruptedException {
        return start(command, places, directory, timeline, viewer, Programs.INSTALLED);
    }

    static RunningApp start(List<String> command, Path places, Path directory, Timeline timeline, Viewer viewer,
            Programs programs) throws IOException, InterruptedException {
        // The loader only warns about a missing library, and the app would stand still later.
        if (!Files.isRegularFile(places)) {
            throw new IOException("There is no library " + places);
        }
        Files.createDirectories(directory);
        final Processes processes = new Processes(timeline);
        try {
            final String display = programs.display().start(processes, directory);
            final Optional<Process> recorder = viewer.file().isEmpty() ? Optional.empty()
                    : Optional.of(programs.display().record(display, processes, directory, viewer.file().get()));
            final String bus = startBus(programs, display, processes, directory);
            startKeyring(programs, display, bus, processes, directory);
            final ProcessBuilder app = inSession(display, bus, command).redirectErrorStream(true)
                    .redirectOutput(directory.resolve("app.log").toFile());
            app.environment().put("LD_PRELOAD", places.toAbsolutePath().toString());
            final Process process = app.start();
            processes.add(process);
            final Process reader = inSession(display, bus, List.of(programs.python(), script(directory).toString(),
                    Long.toString(process.pid()))).redirectError(directory.resolve("reader.log").toFile()).start();
            processes.add(reader);
            return new RunningApp(processes, programs, display, directory, process, recorder, reader);
        } catch (IOException | InterruptedException | RuntimeException ex) {
            processes.close();
            throw ex;
        }
    }

    /** @return Its address. */
    private static String startBus(Programs programs, String display, Processes processes, Path directory)
            throws IOException, InterruptedException {
        final ProcessBuilder builder = new ProcessBuilder(programs.bus(), "--session", "--nofork", "--print-address")
                .redirectError(directory.resolve("bus.log").toFile());
        VirtualDisplay.useOnly(display, builder);
        builder.environment().remove("DBUS_SESSION_BUS_ADDRESS");
        final Process bus = builder.start();
        processes.add(bus);
        return line(new BufferedReader(new InputStreamReader(bus.getInputStream(), StandardCharsets.UTF_8)), programs.bus());
    }

    private static void startKeyring(Programs programs, String display, String bus, Processes processes, Path directory)
            throws IOException, InterruptedException {
        final Path control = Files.createDirectories(directory.resolve("keyring"));
        Files.setPosixFilePermissions(control, PosixFilePermissions.fromString("rwx------"));
        final ProcessBuilder builder = inSession(display, bus, List.of(programs.keyring(), "--foreground", "--unlock",
                "--components=secrets", "--control-directory=" + control)).redirectErrorStream(true)
                .redirectOutput(directory.resolve("keyring.log").toFile());
        // The person's own keyring stays closed.
        builder.environment().put("XDG_DATA_HOME", directory.resolve("keyring-data").toString());
        final Process keyring = builder.start();
        processes.add(keyring);
        try (OutputStream password = keyring.getOutputStream()) {
            password.write(KEYRING_PASSWORD.getBytes(StandardCharsets.UTF_8));
        }
        // The app would otherwise be the first to ask, and the bus would start another keyring for it.
        run(inSession(display, bus, List.of(programs.busControl(), "wait", "--session", "--timeout", "10",
                "org.freedesktop.secrets")), "");
    }

    private static ProcessBuilder inSession(String display, String bus, List<String> command) {
        final ProcessBuilder builder = new ProcessBuilder(command);
        VirtualDisplay.useOnly(display, builder);
        builder.environment().put("DBUS_SESSION_BUS_ADDRESS", bus);
        builder.environment().put("XDG_SESSION_TYPE", "x11");
        builder.environment().remove("AT_SPI_BUS_ADDRESS");
        return builder;
    }

    private static Path script(Path directory) throws IOException {
        final Path script = directory.resolve(READER);
        try (InputStream in = Objects.requireNonNull(RunningApp.class.getResourceAsStream(READER), READER)) {
            Files.copy(in, script, StandardCopyOption.REPLACE_EXISTING);
        }
        return script;
    }

    @Override
    public List<Element> elements() throws IOException, AppFailedException, InterruptedException {
        requireAlive();
        final OutputStream questions = reader.getOutputStream();
        questions.write('\n');
        questions.flush();
        final JsonNode answer = JSON.readTree(line(answers, READER));
        // Something disappeared while it was read. The next look sees what took its place.
        if (answer.has("error")) {
            return List.of();
        }
        final List<Element> elements = new ArrayList<>();
        for (final JsonNode element : answer.required("elements")) {
            final JsonNode bounds = element.required("bounds");
            final Set<String> states = new TreeSet<>();
            element.required("states").forEach(state -> states.add(state.asText()));
            elements.add(new Element(element.required("role").asText(), element.required("label").asText(),
                    element.required("value").asText(), new Rectangle(bounds.get(0).asInt(), bounds.get(1).asInt(),
                    bounds.get(2).asInt(), bounds.get(3).asInt()), states));
        }
        return elements;
    }

    /** For a viewer, the pointer moves like the one of a person: fast at first, and slower near its goal. */
    @Override
    public void pointAt(Point point) throws IOException, AppFailedException, InterruptedException {
        final List<String> moves = new ArrayList<>();
        for (int step = recorder.isPresent() ? 1 : POINTER_STEPS; step <= POINTER_STEPS; step++) {
            final double rest = 1 - (double) step / POINTER_STEPS;
            final double passed = 1 - rest * rest * rest;
            moves.addAll(List.of("mousemove", Long.toString(Math.round(pointer.x + passed * (point.x - pointer.x))),
                    Long.toString(Math.round(pointer.y + passed * (point.y - pointer.y))),
                    "sleep", Double.toString(POINTER_STEP_SECONDS)));
        }
        hand("", moves);
        pointer = point;
    }

    @Override
    public void click() throws IOException, AppFailedException, InterruptedException {
        hand("", List.of("click", "1"));
    }

    @Override
    public void type(String text) throws IOException, AppFailedException, InterruptedException {
        hand(text, List.of("type", "--delay", Integer.toString(KEY_MILLIS), "--file", "-"));
    }

    @Override
    public void press(String keys) throws IOException, AppFailedException, InterruptedException {
        hand("", List.of("key", keys));
    }

    @Override
    public void screenshot(Path file) throws IOException, AppFailedException, InterruptedException {
        requireAlive();
        programs.display().picture(display, file);
    }

    @Override
    public void close() throws IOException, InterruptedException {
        try {
            // It ends the file properly only if it is asked to, and while there is still a screen.
            if (recorder.isPresent()) {
                recorder.get().destroy();
                Processes.awaitEnd(List.of(recorder.get().toHandle()), END_LIMIT);
            }
            final List<ProcessHandle> tree = Processes.tree(process.toHandle());
            process.destroy();
            Processes.awaitEnd(tree, END_LIMIT);
        } finally {
            processes.close();
        }
    }

    private void hand(String input, List<String> arguments) throws IOException, AppFailedException, InterruptedException {
        requireAlive();
        final List<String> command = new ArrayList<>(List.of(programs.hand()));
        command.addAll(arguments);
        final ProcessBuilder builder = new ProcessBuilder(command);
        VirtualDisplay.useOnly(display, builder);
        run(builder, input);
    }

    private void requireAlive() throws AppFailedException {
        if (!process.isAlive()) {
            throw new AppFailedException("The app is no longer running. It ended with exit code " + process.exitValue()
                    + ". Its output is in " + log);
        }
    }

    private static void run(ProcessBuilder builder, String input) throws IOException, InterruptedException {
        final Process program = builder.redirectOutput(Redirect.DISCARD).redirectError(Redirect.INHERIT).start();
        try (OutputStream out = program.getOutputStream()) {
            out.write(input.getBytes(StandardCharsets.UTF_8));
        }
        final int exitCode = program.waitFor();
        if (exitCode != 0) {
            throw new IOException(builder.command().get(0) + " ended with exit code " + exitCode);
        }
    }

    private static String line(BufferedReader reader, String program) throws IOException, InterruptedException {
        final CompletableFuture<@Nullable String> line = CompletableFuture.supplyAsync(() -> {
            try {
                return reader.readLine();
            } catch (IOException ex) {
                return null;
            }
        });
        try {
            final String read = line.get(ANSWER_LIMIT.toSeconds(), TimeUnit.SECONDS);
            if (read != null) {
                return read;
            }
        } catch (TimeoutException | ExecutionException ex) {
            throw new IOException(program + " did not answer within " + ANSWER_LIMIT.toSeconds() + " s", ex);
        }
        throw new IOException(program + " ended without an answer");
    }
}
