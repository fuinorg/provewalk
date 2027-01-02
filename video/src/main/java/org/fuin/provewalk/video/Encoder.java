package org.fuin.provewalk.video;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.concurrent.TimeUnit;
import org.fuin.provewalk.core.VideoRefusedException;

/** Joins pictures, speech, subtitles, and chapters with {@code ffmpeg}. */
final class Encoder implements AutoCloseable {

    static final int PICTURES_PER_SECOND = 25;

    private static final Duration LIMIT = Duration.ofMinutes(10);

    private final Path video;

    /** Takes the name of the video once it is complete. */
    private final Path unfinished;

    private final Process process;

    private final OutputStream pictures;

    private final byte[] data = new byte[Pictures.WIDTH * Pictures.HEIGHT * Integer.BYTES];

    /**
     * Starts with an empty video.
     *
     * @param speeches One file per explanation.
     * @param starts When each of them is heard, in seconds.
     */
    Encoder(Path video, Path subtitles, Path chapters, List<Path> speeches, List<Double> starts, double length,
            String language) throws VideoRefusedException {
        this.video = video;
        this.unfinished = video.resolveSibling(video.getFileName() + ".tmp");
        final List<String> command = new ArrayList<>(List.of("ffmpeg", "-v", "error", "-y", "-f", "rawvideo",
                "-pix_fmt", "bgr0", "-s", Pictures.WIDTH + "x" + Pictures.HEIGHT, "-r", String.valueOf(PICTURES_PER_SECOND),
                "-i", "-", "-i", subtitles.toString(), "-i", chapters.toString()));
        final StringBuilder sound = new StringBuilder();
        final StringBuilder all = new StringBuilder();
        for (int i = 0; i < speeches.size(); i++) {
            command.addAll(List.of("-i", speeches.get(i).toString()));
            sound.append('[').append(i + 3).append(":a]aformat=sample_rates=48000:channel_layouts=stereo,adelay=")
                    .append(Math.round(starts.get(i) * 1000)).append(":all=1[a").append(i).append("];");
            all.append("[a").append(i).append(']');
        }
        sound.append(all).append("amix=inputs=").append(speeches.size()).append(":normalize=0,apad[a]");
        command.addAll(List.of("-filter_complex", sound.toString(), "-map", "0:v", "-map", "[a]", "-map", "1",
                "-map_metadata", "2", "-map_chapters", "2", "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
                "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "160k", "-c:s", "mov_text", "-metadata:s:s:0",
                "language=" + threeLetters(language), "-t",
                String.format(Locale.ROOT, "%.3f", length), "-movflags", "+faststart", "-f", "mp4", unfinished.toString()));
        process = Media.start(new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.INHERIT));
        pictures = process.getOutputStream();
    }

    /** Takes over a picture. {@link #add} shows it. */
    void turnTo(BufferedImage picture) {
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
                .put(((DataBufferInt) picture.getRaster().getDataBuffer()).getData());
    }

    /** Shows the last picture once more. */
    void add() throws IOException {
        pictures.write(data);
    }

    /** Writes the end of the video. */
    void finish() throws IOException, InterruptedException, VideoRefusedException {
        pictures.close();
        if (!process.waitFor(LIMIT.toSeconds(), TimeUnit.SECONDS)) {
            throw new VideoRefusedException("ffmpeg does not come to an end");
        }
        if (process.exitValue() != 0) {
            throw new VideoRefusedException("ffmpeg ended with exit code " + process.exitValue());
        }
        SubtitleTrack.turnOff(unfinished);
        Files.move(unfinished, video, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Ends ffmpeg if the video could not be finished. */
    @Override
    public void close() throws IOException {
        process.destroyForcibly();
        Files.deleteIfExists(unfinished);
    }

    private static String threeLetters(String language) {
        try {
            return Locale.forLanguageTag(language).getISO3Language();
        } catch (MissingResourceException ex) {
            // The code for a language that is not known.
            return "und";
        }
    }
}
