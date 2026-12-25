package com.example.notes;

import java.util.List;
import org.fuin.provewalk.surface.cli.Command;
import org.fuin.provewalk.surface.cli.CommandLine;
import org.fuin.provewalk.surface.cli.Session;

/** Works with the notes in a terminal. */
final class CliNotes implements NotesSurface {

    private final CommandLine commandLine;

    private List<String> shown = List.of();

    CliNotes(CommandLine commandLine) {
        this.commandLine = commandLine;
    }

    @Override
    public void write(String note) throws Exception {
        commandLine.run(Command.of("./notes", "add", note)).orThrow();
    }

    @Override
    public void list() throws Exception {
        // "open" returns the output also while the command is shown to a viewer, "run" does not.
        try (Session session = commandLine.open(Command.of("./notes", "list"))) {
            shown = session.end().orThrow().out().lines().toList();
        }
    }

    @Override
    public List<String> shown() {
        return shown;
    }
}
