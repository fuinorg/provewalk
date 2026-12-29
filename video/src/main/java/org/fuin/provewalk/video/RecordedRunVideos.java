package org.fuin.provewalk.video;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import org.fuin.provewalk.core.Checkpoint;
import org.fuin.provewalk.core.Explanation;
import org.fuin.provewalk.core.Explanations;
import org.fuin.provewalk.core.InvalidExplanationException;
import org.fuin.provewalk.core.Journey;
import org.fuin.provewalk.core.RunFiles;
import org.fuin.provewalk.core.RunStatus;
import org.fuin.provewalk.core.VideoMaker;
import org.fuin.provewalk.core.VideoRefusedException;
import org.jspecify.annotations.Nullable;

/**
 * Makes videos from the recording that lies in the directory of a run: {@code recording.out} and {@code recording.timing} of
 * the terminal, {@code recording.mkv} if the journey also shows another screen, and
 * {@code recording-<name>.mkv} for each screen with a name.
 */
public final class RecordedRunVideos implements VideoMaker {

    static final String RECORDING = "recording";

    /** What a video says in its language. */
    private record Words(String voice, String skipped) {
    }

    private static final Map<String, Words> WORDS =
            Map.of("en", new Words("The voice is AI-generated", "Skipping ahead"),
                    "de", new Words("Die Stimme ist KI-generiert", "Vorgespult"));

    /** For every other language: nothing to read, and the note in the metadata in English. */
    private static final Words OTHERS = new Words("The voice is AI-generated", "");

    /** Seconds in which an explanation appears. */
    private static final double APPEARS = 0.4;

    private final List<SpeechProvider> providers;

    /** Created by the {@link ServiceLoader}. */
    public RecordedRunVideos() {
        this(ServiceLoader.load(SpeechProvider.class).stream().map(ServiceLoader.Provider::get).toList());
    }

    RecordedRunVideos(List<SpeechProvider> providers) {
        this.providers = List.copyOf(providers);
    }

    @Override
    public List<Path> make(Journey journey, RunFiles run, Consumer<String> progress)
            throws IOException, InterruptedException, VideoRefusedException {
        final Checkpoint checkpoint = run.readCheckpoint();
        // A run that has passed may be cleaned up already, but so may one that has stopped.
        final boolean cleaned = checkpoint.status() == RunStatus.CLEANED && checkpoint.stopped() == null
                && checkpoint.current() == null;
        if (checkpoint.status() != RunStatus.PASSED && !cleaned) {
            throw new VideoRefusedException("Run " + run.run() + " has not passed, so there is nothing to show");
        }
        final Path out = recorded(run, ".out");
        final Path timing = recorded(run, ".timing");
        final Path explanations = Objects.requireNonNull(journey.file().toAbsolutePath().getParent(), "A file has a directory");
        final List<Path> videos = new ArrayList<>();
        @Nullable Map<String, List<Span.Still>> stills = null;
        try {
            final List<String> languages = Explanations.check(journey);
            if (languages.isEmpty()) {
                throw new VideoRefusedException(journey.id() + " has no explanations");
            }
            for (final String language : languages) {
                final Explanation explanation = Explanations.read(journey, language);
                final Map<Path, BufferedImage> pictures = pictures(explanation);
                // Planning changes the recording, so every language reads it anew. It is checked before speech is paid for.
                RecordedJourney recorded = RecordedJourney.of(Recording.read(out, timing));
                if (recorded.steps().size() != explanation.steps()) {
                    throw new VideoRefusedException("The recording has " + recorded.steps().size() + " steps, but "
                            + explanation.steps() + " are explained");
                }
                if (stills == null) {
                    stills = stills(run, recorded);
                }
                recorded = recorded.divided(stills);
                for (final Explanation.Part part : explanation.parts()) {
                    if (part.switched() && scene(part, recorded, 0).beforeSwitch() == 0) {
                        throw new VideoRefusedException("Step " + part.step()
                                + " shows no other screen, so its explanation cannot begin with one");
                    }
                }
                final Narrator narrator = Narrator.of(explanations, language, providers,
                        run.directory().toAbsolutePath().resolveSibling("speech"));
                final List<Path> speeches = new ArrayList<>();
                for (final Explanation.Part part : explanation.parts()) {
                    speeches.add(narrator.speak(part.speech()));
                }
                final Path video = run.directory().resolve(journey.id() + "." + language + ".mp4");
                make(run, language, explanation, pictures, speeches, recorded, video);
                progress.accept("video   " + video);
                videos.add(video);
            }
        } catch (InvalidExplanationException ex) {
            throw new VideoRefusedException(String.valueOf(ex.getMessage()));
        }
        return videos;
    }

    /** Reads the pictures that somebody has made for the explanations. */
    private static Map<Path, BufferedImage> pictures(Explanation explanation) throws IOException, VideoRefusedException {
        final Map<Path, BufferedImage> pictures = new HashMap<>();
        for (final Explanation.Part part : explanation.parts()) {
            final Path file = part.picture();
            if (file != null) {
                final BufferedImage picture = ImageIO.read(file.toFile());
                if (picture == null || picture.getWidth() != Pictures.WIDTH || picture.getHeight() != Pictures.OTHER_HEIGHT) {
                    throw new VideoRefusedException(file + " is not a picture of " + Pictures.WIDTH + " x "
                            + Pictures.OTHER_HEIGHT + " pixels");
                }
                pictures.put(file, picture);
            }
        }
        return pictures;
    }

    /** When nothing moves on each screen but the terminal, in the time of the terminal's recording. */
    private static Map<String, List<Span.Still>> stills(RunFiles run, RecordedJourney recorded)
            throws IOException, InterruptedException, VideoRefusedException {
        final Map<String, List<Span.Still>> stills = new HashMap<>();
        for (final Span span : recorded.steps().stream().flatMap(List::stream).toList()) {
            if (span.screen != null && !stills.containsKey(span.screen)) {
                final Path file = recorded(run, ending(span.screen));
                final double begin = Media.begin(file) - clock(recorded);
                stills.put(span.screen, Media.stills(file).stream()
                        .map(still -> new Span.Still(begin + still.begin(), begin + still.end())).toList());
            }
        }
        return stills;
    }

    private static String ending(String screen) {
        return screen.isEmpty() ? ".mkv" : "-" + screen + ".mkv";
    }

    private static double clock(RecordedJourney recorded) throws VideoRefusedException {
        return recorded.clock().orElseThrow(() -> new VideoRefusedException("The recording does not say what time it was"));
    }

    private static void make(RunFiles run, String language, Explanation explanation, Map<Path, BufferedImage> shown,
            List<Path> speeches, RecordedJourney recorded, Path video) throws IOException, InterruptedException, VideoRefusedException {
        final List<Explanation.Part> parts = explanation.parts();
        final List<Double> seconds = new ArrayList<>();
        final List<Plan.Scene> scenes = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            final Explanation.Part part = parts.get(i);
            seconds.add(Media.length(speeches.get(i)));
            scenes.add(scene(part, recorded, seconds.get(i)));
        }
        final Plan plan = Plan.of(recorded.before(), scenes);
        final Words words = WORDS.getOrDefault(language, OTHERS);
        final String name = String.valueOf(video.getFileName()).replaceFirst("\\.mp4$", "");
        final Path subtitles = Files.writeString(video.resolveSibling(name + ".srt"),
                Subtitles.of(parts, plan.starts(), seconds));
        final Path chapters = Files.createTempFile("provewalk", ".chapters");
        final Path pictures = Files.createDirectories(run.directory().resolve("pictures"));
        try {
            Files.writeString(chapters, Subtitles.chapters(explanation.title(), words.voice(), parts, plan));
            final List<Double> heard = plan.starts().stream().map(start -> start + Plan.BEFORE_SPEECH).toList();
            try (OtherScreens others = new OtherScreens(run, recorded, plan);
                    Encoder encoder = new Encoder(video, subtitles, chapters, speeches, heard, plan.length(), language)) {
                draw(explanation, shown, plan, words.skipped(), others, encoder, step -> pictures.resolve(
                        String.format(Locale.ROOT, "%s-%02d.png", name, step)));
                encoder.finish();
            }
        } finally {
            Files.deleteIfExists(chapters);
        }
    }

    /** Nothing is written while the picture before a step is explained. */
    private static Plan.Scene scene(Explanation.Part part, RecordedJourney recorded, double speech) {
        return new Plan.Scene(part.before() ? List.of() : recorded.steps().get(part.step() - 1), speech, part.typing(),
                part.switched());
    }

    /** Names the file that shows the end of an explanation. */
    private interface PictureNames {

        Path of(int number);
    }

    private static void draw(Explanation explanation, Map<Path, BufferedImage> made, Plan plan, String skipping,
            OtherScreens others, Encoder encoder, PictureNames names) throws IOException, VideoRefusedException {
        final Pictures pictures = new Pictures(explanation.title());
        final List<Explanation.Part> parts = explanation.parts();
        final long count = Math.round(plan.length() * Encoder.PICTURES_PER_SECOND);
        int written = 0;
        int part = -1;
        List<Object> shown = List.of();
        for (long i = 0; i < count; i++) {
            final double now = (double) i / Encoder.PICTURES_PER_SECOND;
            boolean fresh = false;
            while (written < plan.written().size() && plan.written().get(written).at() <= now) {
                pictures.terminal.write(plan.written().get(written).data());
                written++;
                fresh = true;
            }
            while (part + 1 < parts.size() && plan.starts().get(part + 1) <= now) {
                part++;
            }
            final String skipped = plan.skipped().stream().filter(each -> each.begin() <= now && now < each.end()).findFirst()
                    .map(each -> String.format(Locale.ROOT, "▶▶  %s  %.0f×", skipping, each.times())).orElse(null);
            final Pictures.Told told = part < 0 ? new Pictures.Told(null, 0, "", skipped)
                    : new Pictures.Told(parts.get(part).bubble(),
                            (float) Math.min(1, (now - plan.starts().get(part)) / APPEARS),
                            parts.get(part).step() + " / " + explanation.steps(), skipped);
            final BufferedImage still = part < 0 ? null : made.get(parts.get(part).picture());
            final Plan.Shown screen = still == null ? screenAt(plan, now) : null;
            final List<Pictures.Ring> rings = plan.clicks().stream()
                    .filter(click -> screen != null && click.screen().equals(screen.screen()))
                    .filter(click -> click.at() <= now && now - click.at() < Pictures.CLICK_SECONDS)
                    .map(click -> new Pictures.Ring((now - click.at()) / Pictures.CLICK_SECONDS, click.point().x, click.point().y))
                    .toList();
            final List<Object> next = List.of(told, still != null ? still : screen == null ? "terminal" : "screen " + screen.screen(), rings);
            if (still != null) {
                if (!next.equals(shown)) {
                    pictures.drawOther(still, rings, told);
                    encoder.turnTo(pictures.picture);
                }
            } else if (screen != null) {
                final OtherScreen other = others.named(screen.screen());
                final double passed = screen.end() > screen.begin()
                        ? Math.min(1, (now - screen.begin()) / (screen.end() - screen.begin())) : 1;
                if (other.show(screen.from() + passed * (screen.to() - screen.from())) || !next.equals(shown)) {
                    pictures.drawOther(other.picture, rings, told);
                    encoder.turnTo(pictures.picture);
                }
            } else if (fresh || !next.equals(shown)) {
                pictures.drawTerminal(told);
                encoder.turnTo(pictures.picture);
            }
            shown = next;
            encoder.add();
            final double end = part + 1 < parts.size() ? plan.starts().get(part + 1) : plan.length();
            if (part >= 0 && (long) Math.ceil(end * Encoder.PICTURES_PER_SECOND) - 1 == i || i == count - 1) {
                ImageIO.write(pictures.picture, "png", names.of(part + 1).toFile());
            }
        }
    }

    /** The other screen stays until the speech has ended, but not once the viewer has turned back to the terminal. */
    private static Plan.@Nullable Shown screenAt(Plan plan, double now) {
        Plan.Shown last = null;
        for (final Plan.Shown each : plan.otherScreen()) {
            if (each.begin() <= now) {
                last = each;
            }
        }
        if (last == null) {
            return null;
        }
        final double end = last.end();
        return plan.returns().stream().anyMatch(time -> end <= time && time <= now) ? null : last;
    }

    /** The recordings of all screens but the terminal that a video shows. */
    private static final class OtherScreens implements AutoCloseable {

        private final Map<String, OtherScreen> screens = new HashMap<>();

        OtherScreens(RunFiles run, RecordedJourney recorded, Plan plan)
                throws IOException, InterruptedException, VideoRefusedException {
            try {
                for (final Plan.Shown shown : plan.otherScreen()) {
                    if (!screens.containsKey(shown.screen())) {
                        screens.put(shown.screen(),
                                new OtherScreen(recorded(run, ending(shown.screen())), clock(recorded)));
                    }
                }
            } catch (IOException | InterruptedException | VideoRefusedException | RuntimeException ex) {
                close();
                throw ex;
            }
        }

        OtherScreen named(String name) {
            return Objects.requireNonNull(screens.get(name), name);
        }

        @Override
        public void close() {
            screens.values().forEach(OtherScreen::close);
        }
    }

    private static Path recorded(RunFiles run, String ending) throws VideoRefusedException {
        final Path file = run.directory().resolve(RECORDING + ending);
        if (!Files.isRegularFile(file)) {
            throw new VideoRefusedException("Run " + run.run() + " has no recording: " + file + " is missing");
        }
        return file;
    }
}
