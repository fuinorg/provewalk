package org.fuin.provewalk.video;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.fuin.provewalk.core.VideoRefusedException;

/** Asks {@code ffprobe} about a recording or a speech. */
final class Media {

    private static final Duration LIMIT = Duration.ofMinutes(1);

    /** All that ffmpeg needs. The key of a speech provider is in the environment, too, and is not for other programs. */
    private static final Set<String> ENVIRONMENT = Set.of("PATH", "HOME", "TMPDIR", "LD_LIBRARY_PATH");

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

    private static double number(Path file, String entry) throws IOException, InterruptedException, VideoRefusedException {
        final Path answer = Files.createTempFile("provewalk-media", ".txt");
        try {
            final Process process = start(new ProcessBuilder(
                    List.of("ffprobe", "-v", "error", "-show_entries", entry, "-of", "csv=p=0", file.toString()))
                    .redirectError(ProcessBuilder.Redirect.INHERIT).redirectOutput(answer.toFile()));
            process.getOutputStream().close();
            if (!process.waitFor(LIMIT.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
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
