package org.fuin.provewalk.video;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.fuin.provewalk.core.VideoRefusedException;

/** Asks {@code ffprobe} about a recording or a speech. */
final class Media {

    private static final Duration LIMIT = Duration.ofMinutes(1);

    /** All that ffmpeg needs. The key of a speech provider is in the environment, too, and is not for other programs. */
    private static final Set<String> ENVIRONMENT = Set.of("PATH", "HOME", "TMPDIR", "LD_LIBRARY_PATH");

    /** Which part of the picture may differ. Measured with an IDE of 1920 x 900, whose cursor blinks. */
    private static final String STILL = "0.00003";

    /** A recording of seven minutes took 8 s. */
    private static final Duration STILLS_LIMIT = Duration.ofMinutes(10);

    private Media() {
    }

    /** Length in seconds. */
    static double length(Path file) throws IOException, InterruptedException, VideoRefusedException {
        return number(file, "format=duration");
    }

    /** Time of the first picture. A recording of a screen has the time of day, in seconds since 1970. */
    static double begin(Path file) throws IOException, InterruptedException, VideoRefusedException {
        return number(file, "format=start_time");
    }

    /**
     * Finds when nothing moves in a recording for longer than {@link Plan#LONGEST_PAUSE}. A blinking cursor does not count,
     * but a moved pointer or a typed word does.
     *
     * @return Seconds since the first picture.
     */
    static List<Span.Still> stills(Path file) throws IOException, InterruptedException, VideoRefusedException {
        final Path answer = Files.createTempFile("provewalk-stills", ".txt");
        try {
            final Process process = start(new ProcessBuilder(List.of("ffmpeg", "-v", "error", "-nostdin", "-i", file.toString(),
                    "-vf", "freezedetect=noise=" + STILL + ":duration=" + Plan.LONGEST_PAUSE + ",metadata=print:file=-",
                    "-an", "-f", "null", "/dev/null"))
                    .redirectError(ProcessBuilder.Redirect.INHERIT).redirectOutput(answer.toFile()));
            if (!ends(process, STILLS_LIMIT)) {
                throw new VideoRefusedException("ffmpeg does not come to an end with " + file);
            }
            if (process.exitValue() != 0) {
                throw new VideoRefusedException("ffmpeg cannot read " + file);
            }
            final List<Span.Still> stills = new ArrayList<>();
            double begin = Double.NaN;
            for (final String line : Files.readAllLines(answer, StandardCharsets.UTF_8)) {
                final String[] parts = line.split("=", 2);
                if (parts[0].equals("lavfi.freezedetect.freeze_start")) {
                    begin = Double.parseDouble(parts[1]);
                } else if (parts[0].equals("lavfi.freezedetect.freeze_end")) {
                    stills.add(new Span.Still(begin, Double.parseDouble(parts[1])));
                    begin = Double.NaN;
                }
            }
            if (!Double.isNaN(begin)) {
                stills.add(new Span.Still(begin, Double.MAX_VALUE));
            }
            return stills;
        } finally {
            Files.deleteIfExists(answer);
        }
    }

    private static double number(Path file, String entry) throws IOException, InterruptedException, VideoRefusedException {
        final Path answer = Files.createTempFile("provewalk-media", ".txt");
        try {
            final Process process = start(new ProcessBuilder(
                    List.of("ffprobe", "-v", "error", "-show_entries", entry, "-of", "csv=p=0", file.toString()))
                    .redirectError(ProcessBuilder.Redirect.INHERIT).redirectOutput(answer.toFile()));
            process.getOutputStream().close();
            if (!ends(process, LIMIT)) {
                throw new VideoRefusedException("ffprobe does not come to an end with " + file);
            }
            final int exitCode = process.exitValue();
            final String text = Files.readString(answer, StandardCharsets.UTF_8).strip();
            try {
                if (exitCode == 0) {
                    return Double.parseDouble(text);
                }
            } catch (NumberFormatException ex) {
                // Told below, with the answer.
            }
            throw new VideoRefusedException("ffprobe cannot read " + file + ": " + text);
        } finally {
            Files.deleteIfExists(answer);
        }
    }

    /** Waits for the end of a program. It does not go on after the limit or an interruption. */
    private static boolean ends(Process process, Duration limit) throws InterruptedException {
        try {
            return process.waitFor(limit.toSeconds(), TimeUnit.SECONDS);
        } finally {
            process.destroyForcibly();
        }
    }

    /** Starts one of the programs of ffmpeg, or says that it is missing. */
    static Process start(ProcessBuilder builder) throws VideoRefusedException {
        builder.environment().keySet().retainAll(ENVIRONMENT);
        try {
            return builder.start();
        } catch (IOException ex) {
            throw new VideoRefusedException("A video needs " + builder.command().get(0) + ", which does not start: "
                    + ex.getMessage());
        }
    }
}
