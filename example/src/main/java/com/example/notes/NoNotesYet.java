package com.example.notes;

import java.util.List;
import org.fuin.provewalk.core.Condition;
import org.fuin.provewalk.core.Context;
import org.fuin.provewalk.core.Entry;
import org.fuin.provewalk.core.Module;
import org.fuin.provewalk.core.ModuleKind;
import org.fuin.provewalk.core.Outcome;
import org.fuin.provewalk.core.Step;

/** The journey begins without notes. It does not delete any: they could be yours. */
@Step("there are no notes yet")
final class NoNotesYet implements Module {

    @Override
    public ModuleKind kind() {
        return ModuleKind.ENVIRONMENT;
    }

    @Override
    public Entry entry(Context context) {
        return Entry.require(noNotes(context));
    }

    @Override
    public void act(Context context) {
        // The run will create this file, and "provewalk clean" removes it.
        context.creates(NotesProject.NOTES, NotesFile.FILE.toString());
    }

    @Override
    public Outcome outcome(Context context) {
        return Outcome.temporary(noNotes(context));
    }

    private static Condition noNotes(Context context) {
        return Condition.equal("no notes exist", List.of(), () -> context.reader(NotesFile.class).notes());
    }
}
