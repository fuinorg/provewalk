package com.example.notes;

import org.fuin.provewalk.core.Condition;
import org.fuin.provewalk.core.Context;
import org.fuin.provewalk.core.Entry;
import org.fuin.provewalk.core.Module;
import org.fuin.provewalk.core.Outcome;
import org.fuin.provewalk.core.Step;

/** The person looks at the list, which must show exactly the notes that are kept. */
@Step(value = "the person lists the notes on {surface}", surface = NotesSurface.class)
final class ListNotes implements Module {

    /** Looking twice does no harm. */
    @Override
    public boolean repeatable() {
        return true;
    }

    @Override
    public Entry entry(Context context) {
        return Entry.require("there are notes", () -> !context.reader(NotesFile.class).notes().isEmpty());
    }

    @Override
    public void act(Context context) throws Exception {
        context.surface(NotesSurface.class).list();
    }

    @Override
    public Outcome outcome(Context context) throws Exception {
        final NotesSurface surface = context.surface(NotesSurface.class);
        return Outcome.temporary(Condition.equal("the list shows every note",
                context.reader(NotesFile.class).notes(), surface::shown));
    }
}
