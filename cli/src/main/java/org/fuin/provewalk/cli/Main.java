package org.fuin.provewalk.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ServiceLoader;
import org.fuin.provewalk.core.Bindings;
import org.fuin.provewalk.core.Call;
import org.fuin.provewalk.core.Checkpoint;
import org.fuin.provewalk.core.InvalidJourneyException;
import org.fuin.provewalk.core.Journey;
import org.fuin.provewalk.core.JourneyReader;
import org.fuin.provewalk.core.Presentation;
import org.fuin.provewalk.core.Project;
import org.fuin.provewalk.core.RunFiles;
import org.fuin.provewalk.core.RunListener;
import org.fuin.provewalk.core.RunRefusedException;
import org.fuin.provewalk.core.RunResult;
import org.fuin.provewalk.core.RunStatus;
import org.fuin.provewalk.core.Runner;
import org.fuin.provewalk.core.Variant;

/** Entry point of the {@code provewalk} command. */
public final class Main {

    /** Everything passed. */
    static final int OK = 0;

    /** A module failed. */
    static final int STOPPED = 1;

    /** Nothing acted: the command or the journey is not valid. */
    static final int REFUSED = 2;

    private static final String USAGE = """
            Usage: provewalk check <journey>   Validate without acting
                   provewalk run <journey>     Run all variants from the beginning
                   provewalk present <journey> Run it for a viewer, visibly in this terminal
                   provewalk resume <run>      Continue a stopped run where it ended
                   provewalk clean <run>       Remove everything a run created

            <journey> is a feature file, and <run> is the name of a run. Runs are saved below "runs" in the current
            directory.
            """;

    private final PrintStream out;

    private final Path runs;

    private final List<Project> projects;

    Main(PrintStream out, Path runs, List<Project> projects) {
        this.out = out;
        this.runs = runs;
        this.projects = projects;
    }

    /** Runs the command and ends the process with its exit code. */
    public static void main(String[] args) throws IOException {
        final List<Project> projects =
                ServiceLoader.load(Project.class).stream().map(ServiceLoader.Provider::get).toList();
        System.exit(new Main(System.out, Path.of("runs"), projects).execute(args));
    }

    int execute(String... args) throws IOException {
        if (args.length != 2 || !List.of("check", "run", "present", "resume", "clean").contains(args[0])) {
            out.print(USAGE);
            return REFUSED;
        }
        if (projects.size() != 1) {
            out.println("Expected exactly one project on the class path, but found " + projects.size());
            return REFUSED;
        }
        final Project project = projects.get(0);
        return switch (args[0]) {
            case "resume" -> resume(project, args[1]);
            case "clean" -> clean(project, args[1]);
            case "present" -> present(project, Path.of(args[1]));
            default -> play(project, project.bindings(), new Printer(), Path.of(args[1]), args[0].equals("check"));
        };
    }

    private int present(Project project, Path file) throws IOException {
        final Optional<Presentation> presentation = project.presentation();
        if (presentation.isEmpty()) {
            out.println("This project has no presentation");
            return REFUSED;
        }
        return play(project, presentation.get().bindings(), new Presenter(presentation.get().scenes()), file, false);
    }

    private int play(Project project, Bindings bindings, RunListener listener, Path file, boolean checkOnly)
            throws IOException {
        if (!Files.isRegularFile(file)) {
            out.println("No such journey: " + file);
            return REFUSED;
        }
        final Journey journey;
        try {
            journey = new JourneyReader(project.modules(), bindings).read(file);
        } catch (InvalidJourneyException ex) {
            out.println(ex.getMessage());
            return REFUSED;
        }
        if (checkOnly) {
            out.println(journey.id() + " is valid: " + count(journey.variants().size(), "variant"));
            return OK;
        }
        final List<RunResult> results = new Runner(bindings, runs, listener).run(journey);
        final int left = journey.variants().size() - results.size();
        if (left > 0) {
            out.println(count(left, "variant") + " did not run");
        }
        return results.stream().allMatch(r -> r.status() == RunStatus.PASSED) ? OK : STOPPED;
    }

    private int resume(Project project, String run) throws IOException {
        final Optional<RunFiles> files = find(run);
        if (files.isEmpty()) {
            return REFUSED;
        }
        final var bindings = project.bindings();
        try {
            final Journey journey = new JourneyReader(project.modules(), bindings)
                    .read(Path.of(files.get().readCheckpoint().file()));
            final RunResult result = new Runner(bindings, runs, new Printer()).resume(journey, files.get());
            return result.status() == RunStatus.PASSED ? OK : STOPPED;
        } catch (InvalidJourneyException | RunRefusedException ex) {
            out.println(ex.getMessage());
            return REFUSED;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            out.println("Interrupted before the run was resumed");
            return STOPPED;
        }
    }

    private int clean(Project project, String run) throws IOException {
        final Optional<RunFiles> files = find(run);
        if (files.isEmpty()) {
            return REFUSED;
        }
        try {
            new Runner(project.bindings(), runs, new Printer()).clean(files.get());
        } catch (RunRefusedException ex) {
            out.println(ex.getMessage());
            return REFUSED;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            out.println("Interrupted; the rest stays registered");
            return STOPPED;
        } catch (Exception ex) {
            out.println("Could not remove everything; the rest stays registered: " + ex);
            return STOPPED;
        }
        out.println("Nothing of " + run + " is left");
        return OK;
    }

    /** Finds a run by its name, which is never a path to somewhere else. */
    private Optional<RunFiles> find(String run) {
        final Path directory = runs.resolve(run);
        final RunFiles files = new RunFiles(directory);
        if (!runs.equals(directory.getParent()) || !Files.isRegularFile(files.checkpoint())) {
            out.println("No such run: " + run);
            return Optional.empty();
        }
        return Optional.of(files);
    }

    private static String count(int number, String noun) {
        return number + " " + noun + (number == 1 ? "" : "s");
    }

    private static String seconds(Duration duration) {
        return String.format(Locale.ROOT, "%.1f s", duration.toMillis() / 1000.0);
    }

    /** Leaves the screen to the scenes until the run has ended. */
    private final class Presenter implements RunListener {

        private final RunListener scenes;

        private Presenter(RunListener scenes) {
            this.scenes = scenes;
        }

        @Override
        public void runStarted(String run, Journey journey, Variant variant) {
            scenes.runStarted(run, journey, variant);
        }

        @Override
        public void moduleStarted(Call call) {
            scenes.moduleStarted(call);
        }

        @Override
        public void modulePassed(Call call, Duration duration) {
            scenes.modulePassed(call, duration);
        }

        @Override
        public void runEnded(RunResult result) {
            scenes.runEnded(result);
            out.println();
            new Printer().runEnded(result);
        }
    }

    private final class Printer implements RunListener {

        @Override
        public void runStarted(String run, Journey journey, Variant variant) {
            out.println(journey.name() + (variant.values().isEmpty() ? "" : " " + variant.values()));
        }

        @Override
        public void moduleRechecked(Call call, String decision) {
            out.println("  resumed " + call.step() + ": " + decision);
        }

        @Override
        public void removed(Checkpoint.Resource resource) {
            out.println("  removed " + resource.type() + " " + resource.name());
        }

        @Override
        public void moduleWaiting(Call call, String reason, Duration elapsed) {
            out.println("  waiting " + call.step() + " (" + seconds(elapsed) + "): " + reason);
        }

        @Override
        public void modulePassed(Call call, Duration duration) {
            out.println("  passed  " + call.step() + " (" + seconds(duration) + ")");
        }

        @Override
        public void runEnded(RunResult result) {
            result.stop().ifPresent(stop -> {
                out.println("  STOPPED " + stop.call().step());
                out.println("          during " + stop.phase().name().toLowerCase(Locale.ROOT) + ": "
                        + stop.reason().replace("\n", "\n          "));
                out.println("          Nothing was cleaned up.");
            });
            out.println(result.status() + (result.resumed() ? " after a resume, which is not a clean run" : "") + ", saved in " + result.files().directory());
        }
    }
}
