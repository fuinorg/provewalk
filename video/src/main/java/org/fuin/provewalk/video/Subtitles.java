package org.fuin.provewalk.video;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.fuin.provewalk.core.Explanation;

/** Writes what is spoken, one subtitle per sentence, and the chapters of the video. */
final class Subtitles {

    private static final Pattern BETWEEN_SENTENCES = Pattern.compile("(?<=[.!?])\\s+");

    private Subtitles() {
    }

    /** In the format SubRip. The time of a sentence follows from its share of the text. */
    static String of(List<Explanation.Part> parts, List<Double> starts, List<Double> speeches) {
        final StringBuilder subtitles = new StringBuilder();
        int number = 0;
        for (int i = 0; i < parts.size(); i++) {
            final String[] sentences = BETWEEN_SENTENCES.split(parts.get(i).speech());
            final int all = Math.max(1, String.join("", sentences).length());
            double now = starts.get(i) + Plan.BEFORE_SPEECH;
            for (final String sentence : sentences) {
                final double end = now + speeches.get(i) * sentence.length() / all;
                number++;
                subtitles.append(number > 1 ? "\n" : "").append(number).append('\n')
                        .append(stamp(now)).append(" --> ").append(stamp(end)).append('\n')
                        .append(sentence).append('\n');
                now = end;
            }
        }
        return subtitles.toString();
    }

    /** In the format that ffmpeg reads metadata from. */
    static String chapters(String title, String comment, List<Explanation.Part> parts, Plan plan) {
        final StringBuilder chapters = new StringBuilder(";FFMETADATA1\ntitle=").append(escaped(title))
                .append("\ncomment=").append(escaped(comment)).append('\n');
        for (int i = 0; i < parts.size(); i++) {
            final double end = i + 1 < parts.size() ? plan.starts().get(i + 1) : plan.length();
            chapters.append("[CHAPTER]\nTIMEBASE=1/1000\nSTART=").append(Math.round(plan.starts().get(i) * 1000))
                    .append("\nEND=").append(Math.round(end * 1000))
                    .append("\ntitle=").append(escaped(parts.get(i).bubble())).append('\n');
        }
        return chapters.toString();
    }

    private static String escaped(String text) {
        return text.replaceAll("([=;#\\\\])", "\\\\$1").replace('\n', ' ');
    }

    private static String stamp(double seconds) {
        final long millis = Math.round(seconds * 1000);
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", millis / 3_600_000, millis / 60_000 % 60,
                millis / 1000 % 60, millis % 1000);
    }
}
