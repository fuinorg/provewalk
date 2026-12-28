package org.fuin.provewalk.surface.intellij;

import java.util.List;
import java.util.Set;

/**
 * A dialog that waits for a person.
 *
 * @param title Its title.
 * @param controls Names by which the controls in it are found.
 * @param texts The pieces of text it shows.
 */
public record Dialog(String title, Set<String> controls, List<String> texts) {

    /** Copies the values. */
    public Dialog {
        controls = Set.copyOf(controls);
        texts = List.copyOf(texts);
    }

    @Override
    public String toString() {
        return "\"" + title + "\": " + String.join(" ", texts);
    }
}
