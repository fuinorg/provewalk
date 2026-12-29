package org.fuin.provewalk.video;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What the viewer sees when. All times are seconds of the video.
 *
 * @param written What the terminal receives.
 * @param starts When each explanation begins.
 * @param skipped Where waiting is shortened.
 * @param otherScreen Where another screen is shown.
 * @param returns When the viewer comes back to the terminal.
 * @param clicks Clicks on the other screen.
 * @param length Length of the video.
 */
record Plan(List<Recording.Written> written, List<Double> starts, List<Skipped> skipped, List<Shown> otherScreen,
        List<Double> returns, List<Clicked> clicks, double length) {

    /** The picture stands this long before somebody speaks. */
    static final double BEFORE_SPEECH = 0.4;

    private static final double AFTER_SPEECH = 0.9;

    /** A picture that stands still longer is shortened if nobody speaks. */
    static final double LONGEST_PAUSE = 1.5;

    /** Waiting is never shortened to less. */
    private static final double SHORTEST_WAIT = 3;

    /** Less shortening than this is not worth telling. */
    private static final double TOLD = 0.7;

    private static final double BEFORE_FIRST = 1;

    private static final double AFTER_LAST = 1.5;

    /** Waiting that passes several times faster. */
    record Skipped(double begin, double end, double times) {
    }

    /** A part of the recording of another screen with this name, whose own times are {@code from} and {@code to}. */
    record Shown(String screen, double begin, double end, double from, double to) {
    }

    /** A click on the screen with this name. */
    record Clicked(String screen, double at, Point point) {
    }

    /**
     * What is to be seen while something is explained.
     *
     * @param spans What was recorded, or nothing while the picture stands.
     * @param speech Length of the speech in seconds.
     * @param typing How many times faster than recorded it may pass.
     * @param switched Whether the explanation begins only when another screen is shown.
     */
    record Scene(List<Span> spans, double speech, double typing, boolean switched) {

        /** How many spans pass before another screen is shown, or 0 if that never happens. */
        int beforeSwitch() {
            for (int i = 1; i < spans.size(); i++) {
                if (!Objects.equals(spans.get(i).screen, spans.get(0).screen)) {
                    return i;
                }
            }
            return 0;
        }
    }

    /** Changes the spans of the scenes: their long pauses are gone afterwards. */
    static Plan of(List<Recording.Written> unexplained, List<Scene> scenes) {
        final List<Recording.Written> written = new ArrayList<>();
        unexplained.forEach(each -> written.add(new Recording.Written(0, each.data())));
        final List<Double> starts = new ArrayList<>();
        final List<Skipped> skipped = new ArrayList<>();
        final List<Shown> shown = new ArrayList<>();
        final List<Double> returns = new ArrayList<>();
        final List<Clicked> clicks = new ArrayList<>();
        double now = BEFORE_FIRST;
        boolean away = false;
        for (final Scene scene : scenes) {
            final double need = BEFORE_SPEECH + scene.speech() + AFTER_SPEECH;
            scene.spans().stream().filter(span -> !span.waiting && span.screen == null)
                    .forEach(span -> span.shortenPauses(LONGEST_PAUSE));
            // The picture before the switch says nothing about the explanation, so it goes soon.
            final int early = scene.switched() ? scene.beforeSwitch() : 0;
            final double before = scene.spans().subList(0, early).stream().mapToDouble(Span::length).sum();
            final double hurried = before > LONGEST_PAUSE ? LONGEST_PAUSE / before : 1;
            final double begin = now + before * hurried;
            starts.add(begin);
            final List<Span> explained = scene.spans().subList(early, scene.spans().size());
            final double watching = explained.stream().filter(span -> !span.waiting && !span.still)
                    .mapToDouble(Span::length).sum();
            final double shortest = explained.stream().filter(span -> span.waiting || span.still)
                    .mapToDouble(Plan::shortest).sum();
            final double typed = watching > 0
                    ? Math.min(1, Math.max(1 / scene.typing(), (need - shortest) / watching)) : 1;
            // The speech decides how much is left, first of a picture that stands still and then of the waiting.
            final double spare = Math.max(0, need - watching * typed - shortest);
            final double still = shortened(explained.stream().filter(span -> span.still).toList());
            final double waiting = shortened(explained.stream().filter(span -> span.waiting).toList());
            final double keptStill = still > 0 ? Math.min(1, spare / still) : 1;
            final double keptWaiting = waiting > 0 ? Math.min(1, Math.max(0, spare - still) / waiting) : 1;
            for (int i = 0; i < scene.spans().size(); i++) {
                final Span span = scene.spans().get(i);
                final double length = i < early ? span.length() * hurried : span.waiting || span.still
                        ? shortest(span) + (span.still ? keptStill : keptWaiting) * (span.length() - shortest(span))
                        : span.length() * typed;
                final double factor = span.length() > 0 ? length / span.length() : 1;
                final double start = now;
                span.written.forEach(each -> written.add(
                        new Recording.Written(start + (each.at() - span.begin) * factor, each.data())));
                if (away && span.screen == null) {
                    returns.add(now);
                }
                away = span.screen != null;
                final String screen = span.screen;
                if (screen != null) {
                    shown.add(new Shown(screen, now, now + length, span.begin, span.end));
                    span.clicks.forEach(click -> clicks.add(
                            new Clicked(screen, start + (click.at() - span.begin) * factor, click.point())));
                }
                if (span.waiting && factor < TOLD) {
                    skipped.add(new Skipped(now, now + length, 1 / factor));
                }
                now += length;
            }
            now = Math.max(now, begin + need);
        }
        return new Plan(written, starts, skipped, shown, returns, clicks, now + AFTER_LAST);
    }

    private static double shortest(Span span) {
        return Math.min(span.length(), span.still ? LONGEST_PAUSE : SHORTEST_WAIT);
    }

    /** How many seconds could be left out at most. */
    private static double shortened(List<Span> spans) {
        return spans.stream().mapToDouble(span -> span.length() - shortest(span)).sum();
    }
}
