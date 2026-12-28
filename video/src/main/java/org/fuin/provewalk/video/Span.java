package org.fuin.provewalk.video;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/** A part of a step in which the viewer either watches or waits, and sees either the terminal or another screen. */
final class Span {

    /** A time in which nothing moves on a screen. */
    record Still(double begin, double end) {
    }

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

    /** Whether nothing moves on the other screen. */
    boolean still;

    Span(boolean waiting, @Nullable String screen, double begin) {
        this.waiting = waiting;
        this.screen = screen;
        this.begin = begin;
        this.end = begin;
    }

    double length() {
        return end - begin;
    }

    /**
     * Divides what is watched on another screen into parts in which something moves and parts in which nothing does. A part
     * also ends at a click, so that its circle is seen for its full time.
     *
     * @param stills When nothing moves, in the time of the recording of the terminal, one after the other.
     */
    List<Span> divided(List<Still> stills) {
        if (waiting || screen == null) {
            return List.of(this);
        }
        final TreeMap<Double, Boolean> parts = new TreeMap<>(Map.of(begin, false));
        for (final Still each : stills) {
            if (each.begin() < end && each.end() > begin) {
                parts.put(Math.max(begin, each.begin()), true);
                if (each.end() < end) {
                    parts.put(each.end(), false);
                }
            }
        }
        for (final Click click : clicks) {
            final Map.@Nullable Entry<Double, Boolean> before = parts.floorEntry(click.at());
            parts.putIfAbsent(click.at(), before != null && before.getValue());
        }
        final List<Span> divided = new ArrayList<>();
        parts.forEach((at, isStill) -> {
            final Span part = new Span(false, screen, at);
            part.still = isStill;
            final @Nullable Double next = parts.higherKey(at);
            part.end = next == null ? end : next;
            part.clicks.addAll(clicks.stream().filter(click -> at <= click.at() && (next == null || click.at() < next)).toList());
            part.written.addAll(written.stream().filter(each -> at <= each.at() && (next == null || each.at() < next)).toList());
            divided.add(part);
        });
        return divided;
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
