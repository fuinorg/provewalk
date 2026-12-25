package com.example.notes;

import org.fuin.provewalk.core.Context;
import org.fuin.provewalk.core.Entry;
import org.fuin.provewalk.core.Module;
import org.fuin.provewalk.core.ModuleKind;
import org.fuin.provewalk.core.Outcome;
import org.fuin.provewalk.core.Step;

/** Nobody acts here. It only looks whether an earlier note has survived what came after it. */
@Step("the note {note} is still there")
final class NoteIsStillThere implements Module {

    @Override
    public ModuleKind kind() {
        return ModuleKind.WAIT;
    }

    @Override
    public Entry entry(Context context) {
        return Entry.none();
    }

    @Override
    public void act(Context context) {
        // Nothing to do.
    }

    @Override
    public Outcome outcome(Context context) {
        return Outcome.lasting("the note is kept",
                () -> context.reader(NotesFile.class).notes().contains(context.value("note")));
    }
}
