package org.fuin.provewalk.video;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A part of a step in which the viewer either watches or waits, and sees either the terminal or another screen. */
final class Span {

    /** A click on the other screen. */
    record Click(double at, Point point) {
    }

    final boolean waiting;

    /** The name of the other screen, which is empty if there is only one, or null for the terminal. */
    final @Nullable String screen;

    final double begin;

    double end;

    List<Recording.Written> written = new ArrayList<>();

    final List<Click> clicks = new ArrayList<>();

    Span(boolean waiting, @Nullable String screen, double begin) {
        this.waiting = waiting;
        this.screen = screen;
        this.begin = begin;
        this.end = begin;
    }

    double length() {
        return end - begin;
    }

    /** Moves what is written after a long pause forward. */
    void shortenPauses(double longest) {
        final List<Recording.Written> moved = new ArrayList<>();
        double saved = 0;
        double last = begin;
        for (final Recording.Written each : written) {
            saved += Math.max(0, each.at() - last - longest);
            last = each.at();
            moved.add(new Recording.Written(each.at() - saved, each.data()));
        }
        saved += Math.max(0, end - last - longest);
        written = moved;
        end -= saved;
    }
}
