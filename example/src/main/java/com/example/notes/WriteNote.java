package com.example.notes;

import org.fuin.provewalk.core.Context;
import org.fuin.provewalk.core.Entry;
import org.fuin.provewalk.core.Module;
import org.fuin.provewalk.core.Outcome;
import org.fuin.provewalk.core.Step;

/** The person writes a note. */
@Step(value = "the person writes the note {note} on {surface}", surface = NotesSurface.class)
final class WriteNote implements Module {

    @Override
    public Entry entry(Context context) {
        return Entry.require("the note does not exist yet", () -> !exists(context));
    }

    @Override
    public void act(Context context) throws Exception {
        context.surface(NotesSurface.class).write(context.value("note"));
    }

    @Override
    public Outcome outcome(Context context) {
        return Outcome.lasting("the note is kept", () -> exists(context));
    }

    private static boolean exists(Context context) throws Exception {
        return context.reader(NotesFile.class).notes().contains(context.value("note"));
    }
}
