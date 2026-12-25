package org.fuin.provewalk.video;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

/** A part of a step in which the viewer either watches or waits, and sees either the terminal or another screen. */
final class Span {

    /** A click on the other screen. */
    record Click(double at, Point point) {
    }

    final boolean waiting;

    final boolean otherScreen;

    final double begin;

    double end;

    List<Recording.Written> written = new ArrayList<>();

    final List<Click> clicks = new ArrayList<>();

    Span(boolean waiting, boolean otherScreen, double begin) {
        this.waiting = waiting;
        this.otherScreen = otherScreen;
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
