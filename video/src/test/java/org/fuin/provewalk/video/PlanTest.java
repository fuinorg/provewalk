package org.fuin.provewalk.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.offset;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.data.Offset;
import org.fuin.provewalk.core.RecordingMark;
import org.fuin.provewalk.core.VideoRefusedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlanTest {

    private static final Offset<Double> EXACT = offset(0.0001);

    @TempDir
    private Path directory;

    private final StringBuilder out = new StringBuilder("Script started\n");

    private final List<String> timing = new ArrayList<>();

    @Test
    void waitingIsShortenedToWhatTheSpeechNeeds() throws Exception {
        wrote(0, RecordingMark.step(1) + "$ build");
        wrote(1, RecordingMark.WAITING);
        wrote(50, "half");
        wrote(50, RecordingMark.WATCHING);
        wrote(1, RecordingMark.END + "report");

        final Plan plan = plan(10, 1);

        assertThat(plan.skipped()).as("the shortened waiting").singleElement().satisfies(skipped -> {
            assertThat(skipped.begin()).as("its begin").isEqualTo(2, EXACT);
            // 0.4 s + 10 s of speech + 0.9 s, without the 2 s in which something is seen.
            assertThat(skipped.end() - skipped.begin()).as("its length").isEqualTo(9.3, EXACT);
            assertThat(skipped.times()).as("how many times faster").isEqualTo(100 / 9.3, EXACT);
        });
        assertThat(plan.written()).as("what is written while the viewer waits keeps its place")
                .anySatisfy(each -> {
                    assertThat(text(each)).isEqualTo("half");
                    assertThat(each.at()).isEqualTo(2 + 9.3 / 2, EXACT);
                });
        assertThat(plan.written()).as("the report is not for the viewer").noneMatch(each -> text(each).contains("report"));
        assertThat(plan.length()).as("the video").isEqualTo(1 + 11.3 + 1.5, EXACT);
    }

    @Test
    void pictureStaysUntilTheSpeechHasEnded() throws Exception {
        wrote(0, RecordingMark.step(1) + "short");
        wrote(1, RecordingMark.step(2) + "next");
        wrote(1, RecordingMark.END);

        final RecordedJourney recorded = recorded();
        final Plan plan = Plan.of(recorded.before(), List.of(new Plan.Scene(recorded.steps().get(0), 8, 1, false),
                new Plan.Scene(recorded.steps().get(1), 1, 1, false)));

        assertThat(plan.starts()).as("the begin of both explanations").hasSize(2);
        assertThat(plan.starts().get(1)).as("the second one waits for the first").isEqualTo(1 + 0.4 + 8 + 0.9, EXACT);
        assertThat(plan.skipped()).as("nothing is skipped").isEmpty();
    }

    @Test
    void explanationBeginsWithTheOtherScreen() throws Exception {
        wrote(0, RecordingMark.step(1) + RecordingMark.screen("ide"));
        wrote(4, RecordingMark.step(2) + RecordingMark.WAITING);
        wrote(9, RecordingMark.screen("browser") + RecordingMark.WATCHING);
        wrote(6, RecordingMark.END);

        final RecordedJourney recorded = recorded();
        final Plan plan = Plan.of(recorded.before(), List.of(new Plan.Scene(recorded.steps().get(0), 2, 1, false),
                new Plan.Scene(recorded.steps().get(1), 7, 1, true)));

        final Plan.Shown browser = plan.otherScreen().get(plan.otherScreen().size() - 1);
        assertThat(browser.screen()).as("the last screen").isEqualTo("browser");
        assertThat(plan.starts().get(1)).as("the explanation").isEqualTo(browser.begin(), EXACT);
        assertThat(browser.begin()).as("the wait is short").isEqualTo(1 + 4 + 1.5, EXACT);
        assertThat(plan.skipped()).as("the viewer is told").singleElement()
                .satisfies(skipped -> assertThat(skipped.times()).as("how many times faster").isEqualTo(6, EXACT));
        assertThat(plan.length()).as("the picture stays for the whole speech")
                .isEqualTo(browser.begin() + 0.4 + 7 + 0.9 + 1.5, EXACT);
    }

    @Test
    void typingGetsOnlyAsFastAsNeeded() throws Exception {
        wrote(0, RecordingMark.step(1));
        for (int i = 0; i < 20; i++) {
            wrote(1, "x");
        }
        wrote(0, RecordingMark.END);

        assertThat(plan(8.7, 3).length()).as("twice as fast is enough").isEqualTo(1 + 10 + 1.5, EXACT);
        assertThat(plan(1, 3).length()).as("never faster than allowed").isEqualTo(1 + 20 / 3.0 + 1.5, EXACT);
    }

    @Test
    void longPauseOfTheTerminalIsShortenedButNotOneOfAnotherScreen() throws Exception {
        wrote(0, RecordingMark.step(1) + "a");
        wrote(10, "b" + RecordingMark.SCREEN);
        wrote(4, RecordingMark.click(7, 9));
        wrote(6, RecordingMark.TERMINAL);
        wrote(1, RecordingMark.END);

        final Plan plan = plan(1, 1);

        assertThat(plan.otherScreen()).as("the other screen").singleElement().satisfies(shown -> {
            assertThat(shown.begin()).as("after the shortened pause").isEqualTo(1 + 1.5, EXACT);
            assertThat(shown.end() - shown.begin()).as("in its own time").isEqualTo(10, EXACT);
            assertThat(shown.from()).as("the place in its recording").isEqualTo(10, EXACT);
        });
        assertThat(plan.clicks()).as("the click").singleElement()
                .satisfies(click -> assertThat(click.at()).isEqualTo(2.5 + 4, EXACT));
        assertThat(plan.returns()).as("back at the terminal").containsExactly(plan.otherScreen().get(0).end());
    }

    @Test
    void stillPictureOfAnotherScreenIsShortenedToWhatTheSpeechNeeds() throws Exception {
        wrote(0, RecordingMark.step(1) + RecordingMark.SCREEN);
        wrote(4, RecordingMark.click(7, 9));
        wrote(8, RecordingMark.END);

        // Something moves until 1 s and between 6 s and 7 s.
        final RecordedJourney recorded = recorded().divided(
                Map.of("", List.of(new Span.Still(1, 6), new Span.Still(7, Double.MAX_VALUE))));
        final Plan silent = Plan.of(recorded.before(), List.of(new Plan.Scene(recorded.steps().get(0), 0.1, 1, false)));
        final Plan told = Plan.of(recorded.before(), List.of(new Plan.Scene(recorded.steps().get(0), 8.7, 1, false)));

        assertThat(silent.length()).as("1 s, 1.5 s to the click, 1.5 s after it, 1 s, and 1.5 s")
                .isEqualTo(1 + 6.5 + 1.5, EXACT);
        assertThat(silent.clicks()).as("the click").singleElement()
                .satisfies(click -> assertThat(click.at()).isEqualTo(1 + 2.5, EXACT));
        assertThat(silent.otherScreen()).as("the last part").last()
                .satisfies(shown -> assertThat(shown.from()).isEqualTo(7, EXACT));
        assertThat(silent.skipped()).as("nothing passes faster to the eye").isEmpty();
        assertThat(told.length()).as("the picture stays while somebody speaks").isEqualTo(1 + 10 + 1.5, EXACT);
    }

    @Test
    void aClickBelongsToItsScreen() throws Exception {
        wrote(0, RecordingMark.step(1) + RecordingMark.screen("window"));
        wrote(4, RecordingMark.click(7, 9));
        wrote(0.1, RecordingMark.screen("browser"));
        wrote(5, RecordingMark.click(1, 2));
        wrote(1, RecordingMark.END);

        assertThat(plan(1, 1).clicks()).as("so that its ring is not drawn on the next one").extracting(Plan.Clicked::screen)
                .containsExactly("window", "browser");
    }

    @Test
    void readsMarksInTheMiddleOfWhatWasWrittenAndAcrossWritings() throws Exception {
        final String mark = RecordingMark.step(1);
        wrote(1, "before" + mark.substring(0, 5));
        wrote(1, mark.substring(5) + "after" + RecordingMark.END);

        final RecordedJourney recorded = recorded();

        assertThat(recorded.before()).as("before the first step").extracting(PlanTest::text).containsExactly("before");
        assertThat(recorded.steps().get(0).get(0).written).as("in the step").extracting(PlanTest::text)
                .containsExactly("after");
    }

    @Test
    void connectsTheRecordingWithTheClock() throws Exception {
        wrote(2, RecordingMark.clock(Instant.ofEpochMilli(100_500)) + RecordingMark.step(1) + RecordingMark.END);

        assertThat(recorded().clock().orElseThrow()).as("the time of day at the begin").isEqualTo(98.5, EXACT);
    }

    @Test
    void refusesARecordingWithoutAnEndOrWithAMissingStep() throws Exception {
        wrote(0, RecordingMark.step(1) + "stopped here");
        assertThatThrownBy(this::recorded).as("a journey that stopped").isInstanceOf(VideoRefusedException.class)
                .hasMessageContaining("no end");
        wrote(0, RecordingMark.step(3) + RecordingMark.END);
        assertThatThrownBy(this::recorded).as("a step is missing").isInstanceOf(VideoRefusedException.class)
                .hasMessageContaining("step 3 follows step 1");
    }

    @Test
    void refusesWhatIsNoRecording() throws Exception {
        wrote(0, "\u001b]7391;provewalk clock\u0007");
        assertThatThrownBy(this::recorded).as("half a mark").isInstanceOf(VideoRefusedException.class)
                .hasMessageContaining("unknown mark: clock");
        timing.set(0, "O 0.1");
        assertThatThrownBy(this::recorded).as("another format").isInstanceOf(VideoRefusedException.class)
                .hasMessageContaining("classic format");
    }

    private void wrote(double later, String text) {
        out.append(text);
        timing.add(later + " " + text.getBytes(StandardCharsets.UTF_8).length);
    }

    private Plan plan(double speech, double typing) throws Exception {
        final RecordedJourney recorded = recorded();
        return Plan.of(recorded.before(), List.of(new Plan.Scene(recorded.steps().get(0), speech, typing, false)));
    }

    private RecordedJourney recorded() throws Exception {
        return RecordedJourney.of(Recording.read(Files.writeString(directory.resolve("r.out"), out),
                Files.write(directory.resolve("r.timing"), timing)));
    }

    private static String text(Recording.Written written) {
        return new String(written.data(), StandardCharsets.UTF_8);
    }
}
