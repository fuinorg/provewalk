package com.example.notes;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Function;
import org.fuin.provewalk.core.Bindings;
import org.fuin.provewalk.core.Journey;
import org.fuin.provewalk.core.ModuleCatalog;
import org.fuin.provewalk.core.Presentation;
import org.fuin.provewalk.core.Project;
import org.fuin.provewalk.core.RunListener;
import org.fuin.provewalk.core.Timeline;
import org.fuin.provewalk.core.Variant;
import org.fuin.provewalk.surface.cli.CommandLine;
import org.fuin.provewalk.surface.cli.VisibleTerminal;

/** Tells Provewalk what this project has: its steps, who checks them, where they act, and how to clean up. */
public final class NotesProject implements Project {

    static final String NOTES = "notes";

    @Override
    public ModuleCatalog modules() {
        return ModuleCatalog.of(new NoNotesYet(), new WriteNote(), new ListNotes(), new NoteIsStillThere());
    }

    @Override
    public Bindings bindings() {
        return bindings(CommandLine::recordedIn);
    }

    /** For videos: the same steps, but the commands are typed visibly. */
    @Override
    public Optional<Presentation> presentation() {
        final VisibleTerminal terminal =
                VisibleTerminal.ofThisProcess(Path.of("").toAbsolutePath(), VisibleTerminal.Pace.VIEWER);
        final RunListener scenes = new RunListener() {
            @Override
            public void runStarted(String run, Journey journey, Variant variant) {
                terminal.clear();
            }
        };
        return Optional.of(new Presentation(
                bindings(timeline -> CommandLine.recordedIn(timeline).visibleIn(terminal)), scenes));
    }

    private static Bindings bindings(Function<Timeline, CommandLine> commandLine) {
        return Bindings.builder()
                .reader(NotesFile.class, new NotesFile())
                .surface("cli", NotesSurface.class, timeline -> new CliNotes(commandLine.apply(timeline)))
                .cleaner(NOTES, name -> Files.deleteIfExists(Path.of(name)))
                .build();
    }
}
