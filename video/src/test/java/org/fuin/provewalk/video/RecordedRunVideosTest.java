package org.fuin.provewalk.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.offset;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.fuin.provewalk.core.Journey;
import org.fuin.provewalk.core.RecordingMark;
import org.fuin.provewalk.core.RunFiles;
import org.fuin.provewalk.core.Variant;
import org.fuin.provewalk.core.VideoRefusedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecordedRunVideosTest {

    private static final int RATE = 8000;

    /** One second of silence, whatever the text is. */
    private static final SpeechProvider SILENCE = new SpeechProvider() {
        @Override
        public String name() {
            return "silence";
        }

        @Override
        public String model() {
            return "silence";
        }

        @Override
        public byte[] speak(String text, String voice, String language) throws IOException {
            final ByteArrayOutputStream file = new ByteArrayOutputStream();
            AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(new byte[2 * RATE]),
                    new AudioFormat(RATE, 16, 1, true, false), RATE), AudioFileFormat.Type.WAVE, file);
            return file.toByteArray();
        }
    };

    @TempDir
    private Path directory;

    private Path run;

    private Journey journey;

    @BeforeEach
    void recordARun() throws Exception {
        run = Files.createDirectories(directory.resolve("runs/one"));
        checkpoint("PASSED");
        final String out = RecordingMark.step(1) + "\u001b[41mfirst" + RecordingMark.step(2) + "second" + RecordingMark.END;
        Files.writeString(run.resolve("recording.out"), "Script started\n" + out);
        Files.writeString(run.resolve("recording.timing"), "0.1 " + out.getBytes(StandardCharsets.UTF_8).length + "\n");
        journey = new Journey("tour", directory.resolve("tour.feature"), "Tour", List.of("one", "two"),
                List.of(new Variant(Map.of(), List.of())));
        Files.writeString(directory.resolve("tour.explain.en.yaml"), """
                journey: tour
                title: "A = tour"
                steps:
                  - step: one
                    bubble: The first
                    speech: This is one. It is short.
                  - step: two
                    bubble: The second
                    speech: This is two.
                """);
        Files.writeString(directory.resolve("voice.en.yaml"), "provider: silence\nvoice: nobody\n");
    }

    @Test
    void makesAVideoWithSubtitlesAndAPictureOfEveryExplanation() throws Exception {
        assumeTrue(Stream.of("ffmpeg", "ffprobe").allMatch(RecordedRunVideosTest::isInstalled), "ffmpeg is not installed");
        final List<String> told = new ArrayList<>();

        final List<Path> videos = make(told);

        assertThat(videos).as("one video per language").containsExactly(run.resolve("tour.en.mp4"));
        assertThat(told).as("the progress").singleElement().asString().contains("tour.en.mp4");
        assertThat(Media.length(videos.get(0))).as("two explanations with their pauses").isEqualTo(1 + 2 * 2.3 + 1.5, offset(0.1));
        assertThat(run.resolve("tour.en.srt")).as("the subtitles").content()
                .startsWith("1\n00:00:01,400 --> ").contains("\nThis is one.\n", "\nIt is short.\n", "\nThis is two.\n");
        assertThat(enabledSubtitles(videos.get(0))).as("the viewer turns the subtitles on").isEqualTo("0");
        assertThat(run.resolveSibling("speech")).as("the kept speech").isDirectoryContaining("glob:**.mp3");
        final BufferedImage first = ImageIO.read(run.resolve("pictures/tour.en-01.png").toFile());
        final BufferedImage second = ImageIO.read(run.resolve("pictures/tour.en-02.png").toFile());
        assertThat(red(first)).as("something was written in the first step").isPositive();
        assertThat(red(second)).as("and more in the second one").isGreaterThan(red(first));
    }

    @Test
    void showsAPictureOfAFileBeforeAStep() throws Exception {
        assumeTrue(Stream.of("ffmpeg", "ffprobe").allMatch(RecordedRunVideosTest::isInstalled), "ffmpeg is not installed");
        final Path explained = directory.resolve("tour.explain.en.yaml");
        Files.writeString(explained, Files.readString(explained).replace("  - step: two\n", """
                  - step: two
                    before:
                      bubble: A table
                      speech: This is a table.
                      picture: table.png
                """));
        paintBlue(100);
        assertThatThrownBy(() -> make(new ArrayList<>())).as("a picture of another size")
                .isInstanceOf(VideoRefusedException.class).hasMessageContaining("table.png");

        paintBlue(Pictures.OTHER_HEIGHT);
        make(new ArrayList<>());

        final int middle = Pictures.HEIGHT / 2;
        assertThat(ImageIO.read(run.resolve("pictures/tour.en-02.png").toFile()).getRGB(900, middle) & 0xffffff)
                .as("the picture before the second step").isEqualTo(0x0000ff);
        assertThat(ImageIO.read(run.resolve("pictures/tour.en-03.png").toFile()).getRGB(900, middle) & 0xffffff)
                .as("the terminal again").isEqualTo(TerminalScreen.BACKGROUND.getRGB() & 0xffffff);
    }

    /** What {@code ffprobe} says: 1 if a player shows the subtitles by itself, nothing without subtitles. */
    private static String enabledSubtitles(Path video) throws Exception {
        final Process process = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "s", "-show_entries",
                "stream_disposition=default", "-of", "csv=p=0", video.toString()).redirectErrorStream(true).start();
        final String said = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        assertThat(process.waitFor()).as("ffprobe: %s", said).isZero();
        return said;
    }

    private void paintBlue(int height) throws IOException {
        final BufferedImage picture = new BufferedImage(Pictures.WIDTH, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < Pictures.WIDTH; x++) {
                picture.setRGB(x, y, 0x0000ff);
            }
        }
        ImageIO.write(picture, "png", directory.resolve("table.png").toFile());
    }

    @Test
    void turnsToTheOtherScreenAndBack() throws Exception {
        assumeTrue(Stream.of("ffmpeg", "ffprobe").allMatch(RecordedRunVideosTest::isInstalled), "ffmpeg is not installed");
        // Blue for a second, then green.
        assertThat(new ProcessBuilder("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "color=blue:s=1920x900:r=25:d=1",
                "-f", "lavfi", "-i", "color=lime:s=1920x900:r=25:d=2", "-filter_complex", "[0][1]concat", "-c:v", "libx264rgb",
                run.resolve("recording.mkv").toString()).inheritIO().start().waitFor()).as("the recording of a screen").isZero();
        final String first = RecordingMark.clock(Instant.EPOCH) + RecordingMark.step(1) + RecordingMark.SCREEN;
        final String second = RecordingMark.step(2);
        final String third = RecordingMark.TERMINAL + "back" + RecordingMark.END;
        Files.writeString(run.resolve("recording.out"), "Script started\n" + first + second + third);
        Files.writeString(run.resolve("recording.timing"),
                "0 " + first.length() + "\n0.8 " + second.length() + "\n1.7 " + third.length() + "\n");

        make(new ArrayList<>());

        final int middle = Pictures.HEIGHT / 2;
        assertThat(ImageIO.read(run.resolve("pictures/tour.en-01.png").toFile()).getRGB(900, middle) & 0x00f0f0)
                .as("the first step stays at its last picture, which is blue").isEqualTo(0x0000f0);
        final BufferedImage end = ImageIO.read(run.resolve("pictures/tour.en-02.png").toFile());
        assertThat(end.getRGB(900, middle) & 0xffffff).as("the terminal at the end").isEqualTo(TerminalScreen.BACKGROUND.getRGB() & 0xffffff);
    }

    @Test
    void turnsFromOneScreenToAnother() throws Exception {
        assumeTrue(Stream.of("ffmpeg", "ffprobe").allMatch(RecordedRunVideosTest::isInstalled), "ffmpeg is not installed");
        for (final String screen : List.of("blue", "lime")) {
            assertThat(new ProcessBuilder("ffmpeg", "-v", "error", "-f", "lavfi", "-i", "color=" + screen + ":s=1920x900:r=25:d=2",
                    "-c:v", "libx264rgb", run.resolve("recording-" + screen + ".mkv").toString()).inheritIO().start().waitFor())
                    .as("the recording of a screen").isZero();
        }
        final String first = RecordingMark.clock(Instant.EPOCH) + RecordingMark.step(1) + RecordingMark.screen("blue");
        final String second = RecordingMark.step(2) + RecordingMark.screen("lime");
        Files.writeString(run.resolve("recording.out"), "Script started\n" + first + second + RecordingMark.END);
        Files.writeString(run.resolve("recording.timing"),
                "0 " + first.length() + "\n0.8 " + second.length() + "\n1 " + RecordingMark.END.length() + "\n");

        make(new ArrayList<>());

        final int middle = Pictures.HEIGHT / 2;
        assertThat(ImageIO.read(run.resolve("pictures/tour.en-01.png").toFile()).getRGB(900, middle) & 0x00f0f0)
                .as("the first screen").isEqualTo(0x0000f0);
        assertThat(ImageIO.read(run.resolve("pictures/tour.en-02.png").toFile()).getRGB(900, middle) & 0x00f0f0)
                .as("the second screen").isEqualTo(0x00f000);

        Files.delete(run.resolve("recording-lime.mkv"));
        assertThatThrownBy(() -> make(new ArrayList<>())).as("a screen that was not recorded")
                .isInstanceOf(VideoRefusedException.class).hasMessageContaining("recording-lime.mkv is missing");
    }

    @Test
    void failedVideoLeavesTheOldOne() throws Exception {
        assumeTrue(Stream.of("ffmpeg", "ffprobe").allMatch(RecordedRunVideosTest::isInstalled), "ffmpeg is not installed");
        final Path video = Files.writeString(run.resolve("tour.en.mp4"), "old");
        final Path subtitles = Files.writeString(run.resolve("a.srt"), "");
        try (Encoder encoder = new Encoder(video, subtitles, run.resolve("missing"), List.of(), List.of(), 1, "en")) {
            assertThatThrownBy(encoder::finish).as("chapters are missing").isInstanceOf(VideoRefusedException.class);
        }
        assertThat(video).as("the old video").hasContent("old");
        assertThat(run.resolve("tour.en.mp4.tmp")).as("the unfinished one").doesNotExist();
    }

    @Test
    void refusesWhatCannotBeShown() throws Exception {
        checkpoint("STOPPED");
        assertThatThrownBy(() -> make(new ArrayList<>())).as("a stopped run").isInstanceOf(VideoRefusedException.class)
                .hasMessageContaining("has not passed");
        checkpoint("CLEANED", ", \"stopped\": {\"module\": \"m\", \"step\": \"two\", \"phase\": \"OUTCOME\", \"reason\": \"r\", \"results\": {}}");
        assertThatThrownBy(() -> make(new ArrayList<>())).as("a stopped run that was cleaned up")
                .isInstanceOf(VideoRefusedException.class).hasMessageContaining("has not passed");
        checkpoint("PASSED");
        final Path explained = directory.resolve("tour.explain.en.yaml");
        final String text = Files.readString(explained);
        Files.writeString(explained, text + "    switched: true\n");
        assertThatThrownBy(() -> make(new ArrayList<>())).as("an explanation of a screen that is not shown")
                .isInstanceOf(VideoRefusedException.class).hasMessageContaining("Step 2 shows no other screen");
        Files.writeString(explained, text);
        Files.delete(run.resolve("recording.timing"));
        assertThatThrownBy(() -> make(new ArrayList<>())).as("a run that was not recorded")
                .isInstanceOf(VideoRefusedException.class).hasMessageContaining("recording.timing is missing");
    }

    private List<Path> make(List<String> told) throws Exception {
        return new RecordedRunVideos(List.of(SILENCE)).make(journey, new RunFiles(run), told::add);
    }

    private void checkpoint(String status) throws IOException {
        checkpoint(status, "");
    }

    private void checkpoint(String status, String more) throws IOException {
        Files.writeString(run.resolve("checkpoint.json"), """
                {"run": "one", "journey": "tour", "file": "tour.feature", "variant": {}, "status": "%s", "resumed": false,
                 "created": [], "completed": []%s}
                """.formatted(status, more));
    }

    private static long red(BufferedImage picture) {
        return Stream.of(picture.getRGB(0, 0, Pictures.WIDTH, Pictures.HEIGHT, null, 0, Pictures.WIDTH))
                .flatMapToInt(java.util.Arrays::stream).filter(rgb -> (rgb & 0xffffff) == 0xef6b73).count();
    }

    static boolean isInstalled(String program) {
        return Stream.of(System.getenv("PATH").split(File.pathSeparator)).anyMatch(each -> Files.isExecutable(Path.of(each, program)));
    }
}
