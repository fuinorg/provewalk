package org.fuin.provewalk.video;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.regex.Pattern;
import org.fuin.provewalk.core.VideoRefusedException;
import org.jspecify.annotations.Nullable;

/**
 * A recording, divided into the steps of the journey.
 *
 * @param before What is written before the first step.
 * @param steps The parts of each step.
 * @param clock The time of day at the beginning of the recording, in seconds since 1970, if the recording says it.
 */
record RecordedJourney(List<Recording.Written> before, List<List<Span>> steps, OptionalDouble clock) {

    private static final Pattern MARK = Pattern.compile("end|screen( [a-z0-9-]{1,30})?|terminal|waiting|watching|clock [0-9]{1,18}"
            + "|step [0-9]{1,9}|click -?[0-9]{1,9} -?[0-9]{1,9}");

    /**
     * Finds out where the other screens stand still.
     *
     * @param stills When nothing moves on the screen with this name, in the time of the recording of the terminal.
     */
    RecordedJourney divided(Map<String, List<Span.Still>> stills) {
        return new RecordedJourney(before, steps.stream().map(spans -> spans.stream()
                .flatMap(span -> span.divided(stills.getOrDefault(Objects.requireNonNullElse(span.screen, ""), List.of())).stream())
                .toList()).toList(), clock);
    }

    static RecordedJourney of(List<Recording.Event> events) throws VideoRefusedException {
        final List<Recording.Written> before = new ArrayList<>();
        final List<List<Span>> steps = new ArrayList<>();
        OptionalDouble clock = OptionalDouble.empty();
        @Nullable String screen = null;
        Span current = new Span(false, null, 0);
        for (final Recording.Event event : events) {
            current.end = event.at();
            if (event instanceof Recording.Written written) {
                (steps.isEmpty() ? before : current.written).add(written);
                continue;
            }
            final String content = ((Recording.Mark) event).content();
            if (!MARK.matcher(content).matches()) {
                throw new VideoRefusedException("The recording has an unknown mark: " + content);
            }
            final String[] words = content.split(" ");
            Span next = current;
            switch (words[0]) {
                case "end" -> {
                    return new RecordedJourney(before, steps, clock);
                }
                case "clock" -> clock = OptionalDouble.of(Long.parseLong(words[1]) / 1000.0 - event.at());
                case "click" -> current.clicks.add(new Span.Click(event.at(),
                        new Point(Integer.parseInt(words[1]), Integer.parseInt(words[2]))));
                case "step" -> {
                    if (Integer.parseInt(words[1]) != steps.size() + 1) {
                        throw new VideoRefusedException("In the recording, step " + words[1] + " follows step " + steps.size());
                    }
                    steps.add(new ArrayList<>());
                    next = new Span(false, screen, event.at());
                }
                case "screen", "terminal" -> {
                    final @Nullable String seen = words[0].equals("terminal") ? null : words.length > 1 ? words[1] : "";
                    if (!Objects.equals(screen, seen)) {
                        screen = seen;
                        next = new Span(current.waiting, screen, event.at());
                    }
                }
                case "waiting", "watching" -> {
                    if (current.waiting != words[0].equals("waiting")) {
                        next = new Span(!current.waiting, screen, event.at());
                    }
                }
                default -> throw new IllegalStateException(content);
            }
            if (next != current && !steps.isEmpty()) {
                steps.get(steps.size() - 1).add(next);
                current = next;
            }
        }
        throw new VideoRefusedException("The recording has no end. Did the journey stop?");
    }
}
