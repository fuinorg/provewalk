package org.fuin.provewalk.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.ServiceLoader;
import org.fuin.provewalk.core.Bindings;
import org.fuin.provewalk.core.Explanations;
import org.fuin.provewalk.core.InvalidExplanationException;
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

/** Entry point of the {@code provewalk} command. */
public final class Main {

    /** Everything passed. */
    static final int OK = 0;

    /** A module failed. */
    static final int STOPPED = 1;

    /** Nothing acted: the command or the journey is not valid. */
    static final int REFUSED = 2;

    private static final String USAGE = """
            Usage: provewalk check <journey>   Validate it and its explanations without acting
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
            case "check" -> check(project, Path.of(args[1]));
            default -> run(project, Path.of(args[1]));
        };
    }

    private int present(Project project, Path file) throws IOException {
        final Optional<Presentation> presentation = project.presentation();
        if (presentation.isEmpty()) {
            out.println("This project has no presentation");
            return REFUSED;
        }
        final Optional<Journey> journey = read(project, presentation.get().bindings(), file);
        if (journey.isEmpty() || explained(journey.get()).isEmpty()) {
            return REFUSED;
        }
        return play(presentation.get().bindings(), new Presenter(presentation.get().scenes(), new Printer(out)),
                journey.get());
    }

    private int run(Project project, Path file) throws IOException {
        final Bindings bindings = project.bindings();
        final Optional<Journey> journey = read(project, bindings, file);
        return journey.isPresent() ? play(bindings, new Printer(out), journey.get()) : REFUSED;
    }

    /** The languages in which a journey is explained, or empty after saying what does not fit. */
    private Optional<List<String>> explained(Journey journey) throws IOException {
        try {
            return Optional.of(Explanations.check(journey));
        } catch (InvalidExplanationException ex) {
            out.println(ex.getMessage());
            return Optional.empty();
        }
    }

    private int check(Project project, Path file) throws IOException {
        final Optional<Journey> journey = read(project, project.bindings(), file);
        if (journey.isEmpty()) {
            return REFUSED;
        }
        final Optional<List<String>> languages = explained(journey.get());
        if (languages.isEmpty()) {
            return REFUSED;
        }
        out.println(journey.get().id() + " is valid: " + count(journey.get().variants().size(), "variant")
                + (languages.get().isEmpty() ? "" : ", explained in " + String.join(", ", languages.get())));
        return OK;
    }

    private int play(Bindings bindings, RunListener listener, Journey journey) throws IOException {
        final List<RunResult> results = new Runner(bindings, runs, listener).run(journey);
        final int left = journey.variants().size() - results.size();
        if (left > 0) {
            out.println(count(left, "variant") + " did not run");
        }
        return results.stream().allMatch(r -> r.status() == RunStatus.PASSED) ? OK : STOPPED;
    }

    /** Reads a journey, or says why it cannot be played. */
    private Optional<Journey> read(Project project, Bindings bindings, Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            out.println("No such journey: " + file);
            return Optional.empty();
        }
        try {
            return Optional.of(new JourneyReader(project.modules(), bindings).read(file));
        } catch (InvalidJourneyException ex) {
            out.println(ex.getMessage());
            return Optional.empty();
        }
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
            final RunResult result = new Runner(bindings, runs, new Printer(out)).resume(journey, files.get());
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
            new Runner(project.bindings(), runs, new Printer(out)).clean(files.get());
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
}
