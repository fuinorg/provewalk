package org.fuin.provewalk.video;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.fuin.provewalk.core.VideoRefusedException;

/** What a terminal received and when, as the system program {@code script} records it. */
final class Recording {

    /** Something that happened at a time, in seconds since the beginning of the recording. */
    sealed interface Event {

        double at();
    }

    /** Something was written. */
    record Written(double at, byte[] data) implements Event {
    }

    /** One of the marks of {@link org.fuin.provewalk.core.RecordingMark}, by its content. */
    record Mark(double at, String content) implements Event {
    }

    private static final Pattern MARK = Pattern.compile("\u001b\\]7391;provewalk ([^\u0007]*)\u0007");

    private Recording() {
    }

    /**
     * Reads a recording in the classic format of {@code script}.
     *
     * @param out What was written, after a first line of {@code script}.
     * @param timing One line per writing, with the seconds since the last one and the number of bytes.
     */
    static List<Event> read(Path out, Path timing) throws IOException, VideoRefusedException {
        // One character per byte, so that a position in the text is one in the file.
        final String file = Files.readString(out, StandardCharsets.ISO_8859_1);
        final String text = file.substring(file.indexOf('\n') + 1);
        final Matcher mark = MARK.matcher(text);
        boolean found = mark.find();
        final List<Event> events = new ArrayList<>();
        double now = 0;
        int end = 0;
        int position = 0;
        for (final String line : Files.readAllLines(timing, StandardCharsets.US_ASCII)) {
            final String[] parts = line.split(" ");
            if (parts.length != 2) {
                throw new VideoRefusedException(timing + " is not in the classic format of script: " + line);
            }
            try {
                now += Double.parseDouble(parts[0]);
                end = Math.min(text.length(), end + Integer.parseInt(parts[1]));
            } catch (NumberFormatException ex) {
                throw new VideoRefusedException(timing + " is not in the classic format of script: " + line);
            }
            // A mark counts at the time of its first byte, also if the rest of it came later.
            while (found && mark.start() < end) {
                write(events, now, text, position, mark.start());
                events.add(new Mark(now, mark.group(1)));
                position = mark.end();
                found = mark.find();
            }
            write(events, now, text, position, end);
            position = Math.max(position, end);
        }
        return events;
    }

    private static void write(List<Event> events, double now, String text, int from, int to) {
        if (from < to) {
            events.add(new Written(now, text.substring(from, to).getBytes(StandardCharsets.ISO_8859_1)));
        }
    }
}
