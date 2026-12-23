package org.fuin.provewalk.surface.intellij;

import java.util.List;

/**
 * A row that a tree shows.
 *
 * @param number Its position, starting at 0.
 * @param path Texts from the top level down to this row, which is the last one.
 */
public record Row(int number, List<String> path) {

    /** Copies the path. */
    public Row {
        path = List.copyOf(path);
    }

    /** What the row itself shows. */
    public String text() {
        return path.get(path.size() - 1);
    }
}
