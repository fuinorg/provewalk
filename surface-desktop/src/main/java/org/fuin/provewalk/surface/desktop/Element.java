package org.fuin.provewalk.surface.desktop;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Something the app shows, as it describes it to a screen reader.
 *
 * @param role What it is, such as {@code button}, {@code text} for a field, or {@code check box}.
 * @param label What it says. An app often joins several texts, one per line.
 * @param value What was typed into it, or empty.
 * @param bounds Where it is on the screen. It can be scrolled out of sight.
 * @param states Such as {@code checked}, {@code selected}, or {@link #CLICKABLE}.
 */
public record Element(String role, String label, String value, Rectangle bounds, Set<String> states) {

    /** A button. */
    public static final String BUTTON = "button";

    /** A field for text. */
    public static final String FIELD = "text";

    /** The state of something that takes a click now. A disabled button does not have it. */
    public static final String CLICKABLE = "clickable";

    /** Whether a person can click it now. Only a button says so reliably, and everything else counts as usable. */
    public boolean usable() {
        return !role.equals(BUTTON) || states.contains(CLICKABLE);
    }

    /** The lines of the label. */
    public List<String> lines() {
        return label.lines().toList();
    }

    /** The middle. */
    public Point center() {
        return new Point((int) bounds.getCenterX(), (int) bounds.getCenterY());
    }

    /** A button with this text as one of its lines. */
    public static Predicate<Element> button(String line) {
        return is(BUTTON, line);
    }

    /** A field with this text as one of the lines of its label. */
    public static Predicate<Element> field(String line) {
        return is(FIELD, line);
    }

    /** Something with this text as one of its lines, whatever its role is. */
    public static Predicate<Element> says(String line) {
        return element -> element.lines().contains(line);
    }

    private static Predicate<Element> is(String role, String line) {
        return says(line).and(element -> element.role().equals(role));
    }
}
