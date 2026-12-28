package org.fuin.provewalk.surface.intellij;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A control that the IDE shows.
 *
 * @param name Its fixed component name, or its class or what a screen reader calls it if the IDE gave it none.
 * @param enabled Whether a person can use it.
 * @param texts The pieces of text it shows.
 * @param bounds Where it is on the screen.
 */
public record Control(String name, boolean enabled, List<Text> texts, Rectangle bounds) {

    /**
     * A piece of text.
     *
     * @param text What a person reads.
     * @param at Where it begins on the screen, in the middle of its line.
     */
    public record Text(String text, Point at) {

        /** Copies the values. */
        public Text {
            at = new Point(at);
        }

        @Override
        public Point at() {
            return new Point(at);
        }
    }

    /** Copies the values. */
    public Control {
        texts = List.copyOf(texts);
        bounds = new Rectangle(bounds);
    }

    @Override
    public Rectangle bounds() {
        return new Rectangle(bounds);
    }

    /** Everything it shows. */
    public String text() {
        return texts.stream().map(Text::text).collect(Collectors.joining());
    }

    Point center() {
        return new Point((int) bounds.getCenterX(), (int) bounds.getCenterY());
    }
}
