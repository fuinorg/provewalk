package org.fuin.provewalk.surface.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Point;
import java.awt.Rectangle;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.fuin.provewalk.core.RecordingMark;
import org.fuin.provewalk.display.Viewer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppTest {

    private static final Duration SOON = Duration.ofSeconds(5);

    private static final Duration NEVER = Duration.ofMillis(100);

    @TempDir
    private Path directory;

    private final Screen screen = new Screen();

    /** What the timeline contains. */
    private final List<String> saved = new ArrayList<>();

    @Test
    void clicksOnlyWhatStandsStill() throws Exception {
        screen.looks.add(List.of(button("Start", 10)));
        screen.looks.add(List.of(button("Start", 50)));
        screen.looks.add(List.of(button("Start", 90)));

        app(Viewer.NOBODY).click("the button", Element.button("Start"), SOON);

        assertThat(screen.done).as("a moving dialog would put something else under the pointer")
                .containsExactly("point 20,95", "click");
    }

    @Test
    void doesNotChooseBetweenTwo() {
        screen.looks.add(List.of(button("Start", 10), button("Start", 50)));

        assertThatThrownBy(() -> app(Viewer.NOBODY).click("the button", Element.button("Start"), NEVER)).as("both fit")
                .isInstanceOf(AppFailedException.class).hasMessageContaining("the button").hasMessageContaining("stopped.png");
        assertThat(screen.done).as("nothing was clicked").isEmpty();
    }

    @Test
    void waitsUntilAButtonCanBeUsed() throws Exception {
        screen.looks.add(List.of(disabled("Start")));
        screen.looks.add(List.of(disabled("Start")));
        screen.looks.add(List.of(disabled("Start")));
        screen.looks.add(List.of(button("Start", 10)));

        app(Viewer.NOBODY).click("the button", Element.button("Start"), SOON);

        assertThat(screen.looks).as("a click before would do nothing").hasSize(1);
        assertThat(screen.done).as("it was clicked once").containsExactly("point 20,15", "click");
    }

    @Test
    void saysThatAButtonStayedDisabled() {
        screen.looks.add(List.of(disabled("Start")));

        assertThatThrownBy(() -> app(Viewer.NOBODY).click("the button", Element.button("Start"), NEVER))
                .as("otherwise one would look for a missing button").isInstanceOf(AppFailedException.class)
                .hasMessageContaining("the button: shown, but could not be used within");
        assertThat(screen.done).as("nothing was clicked").isEmpty();
    }

    @Test
    void doesNotTakeAnUnreadableAppForAnEmptyOne() {
        screen.unreadable = Integer.MAX_VALUE;

        assertThatThrownBy(() -> app(Viewer.NOBODY).awaitGone("the check", Element.says("Wait"), NEVER))
                .as("a frozen app would look as if the check had ended").isInstanceOf(AppFailedException.class)
                .hasMessageContaining("does not answer");
    }

    @Test
    void looksAgainWhenTheAppChangedMeanwhile() throws Exception {
        screen.looks.add(List.of(button("Start", 10)));
        screen.unreadable = 2;

        app(Viewer.NOBODY).click("the button", Element.button("Start"), SOON);

        assertThat(screen.done).as("the next look succeeded").containsExactly("point 20,15", "click");
    }

    @Test
    void replacesWhatIsInAField() throws Exception {
        screen.looks.add(List.of(field("Its name", "")));

        app(Viewer.NOBODY).fill("the name", Element.field("Its name"), "new", SOON);

        assertThat(screen.done).as("the old text is selected first").containsExactly("point 20,15", "click", "press ctrl+a",
                "type new");
    }

    @Test
    void saysThatAFieldDidNotTakeTheText() {
        screen.looks.add(List.of(field("Its name", "")));
        screen.takesText = false;

        assertThatThrownBy(() -> app(Viewer.NOBODY).fill("the name", Element.field("Its name"), "new", NEVER))
                .as("the cursor was elsewhere").isInstanceOf(AppFailedException.class).hasMessageContaining("contains \"new\"");
    }

    @Test
    void pastesATextWithoutSavingIt() throws Exception {
        screen.looks.add(List.of(field("Address", "")));

        app(Viewer.NOBODY).pasteUnsaved("the address", Element.field("Address"), "10.1.2.3", SOON);

        assertThat(screen.done).as("the old text is replaced at once").containsExactly("point 20,15", "click", "press ctrl+a",
                "paste 10.1.2.3");
        assertThat(saved).as("timeline").anyMatch(event -> event.contains("the address"))
                .noneMatch(event -> event.contains("10.1.2.3"));
    }

    @Test
    void doesNotSaveWhatTheFieldContainedBefore() throws Exception {
        screen.looks.add(List.of(field("Address 10.1.2.3", "10.1.2.3")));

        app(Viewer.NOBODY).pasteUnsaved("the address", element -> element.label().startsWith("Address"), "10.1.2.3", SOON);

        assertThat(saved).as("timeline").isNotEmpty().noneMatch(event -> event.contains("10.1.2.3"));
    }

    @Test
    void aFailureDoesNotSayWhatWasPasted() {
        screen.looks.add(List.of(field("Address", "")));
        screen.takesText = false;

        assertThatThrownBy(() -> app(Viewer.NOBODY).pasteUnsaved("the address", Element.field("Address"), "10.1.2.3", NEVER))
                .as("a failure is saved with the run").isInstanceOf(AppFailedException.class)
                .hasMessageContaining("the address contains what was pasted").hasMessageNotContaining("10.1.2.3");
    }

    @Test
    void doesNotTakeAnotherFieldForTheOneItPastedInto() {
        screen.looks.add(List.of(field("Address", ""),
                new Element(Element.FIELD, "Backup address", "10.1.2.3", new Rectangle(10, 50, 20, 10), Set.of("editable"))));
        screen.takesText = false;

        assertThatThrownBy(() -> app(Viewer.NOBODY).pasteUnsaved("the address", Element.field("Address"), "10.1.2.3", NEVER))
                .as("the address is still empty").isInstanceOf(AppFailedException.class)
                .hasMessageContaining("the address contains what was pasted");
    }

    @Test
    void everyScreenHasARecordingNamedAfterItAlone() {
        final Viewer viewer = Viewer.of(new PrintStream(OutputStream.nullOutputStream(), true, StandardCharsets.UTF_8),
                directory.resolve("screen.mkv"), Duration.ZERO, Duration.ZERO);

        assertThat(viewer.at("ide").at("browser").file()).as("the file").contains(directory.resolve("screen-browser.mkv"));
    }

    @Test
    void entersAPasswordWithoutSavingIt() throws Exception {
        app(Viewer.NOBODY).enterUnsaved("the new password", "hidden");

        assertThat(screen.done).as("what the app gets").containsExactly("type hidden", "press Return");
        assertThat(saved).as("timeline").hasSize(1).noneMatch(event -> event.contains("hidden"));
    }

    @Test
    void pressesKeysOneAfterTheOther() throws Exception {
        app(Viewer.NOBODY).press("Tab", "space");

        assertThat(screen.done).as("keys").containsExactly("press Tab", "press space");
    }

    @Test
    void turnsTheWheelOverAnElement() throws Exception {
        screen.looks.add(List.of(field("List", "")));

        app(Viewer.NOBODY).turnWheel("the list", Element.field("List"), 12, SOON);

        assertThat(screen.done).as("the app scrolls what is under the pointer").containsExactly("point 20,15", "wheel 12");
    }

    @Test
    void tellsARecordingWhatTheViewerSees() throws Exception {
        screen.looks.add(List.of(button("Start\nnow", 10)));
        final ByteArrayOutputStream marks = new ByteArrayOutputStream();
        final App app = app(Viewer.of(new PrintStream(marks, true, StandardCharsets.UTF_8), directory.resolve("screen.mkv"),
                Duration.ZERO, Duration.ZERO));

        app.awaitReady("the button", Element.button("now"), SOON);
        app.click("the button", Element.button("now"), SOON);

        assertThat(marks.toString(StandardCharsets.UTF_8)).as("it waits, sees the screen, and then the click").isEqualTo(
                RecordingMark.WAITING + RecordingMark.SCREEN + RecordingMark.WATCHING + RecordingMark.click(20, 15));
    }

    @Test
    void tellsARecordingWhichOfSeveralScreensTheViewerSees() throws Exception {
        screen.looks.add(List.of(button("Start", 10)));
        final ByteArrayOutputStream marks = new ByteArrayOutputStream();
        final Viewer viewer = Viewer.of(new PrintStream(marks, true, StandardCharsets.UTF_8), directory.resolve("screen.mkv"),
                Duration.ZERO, Duration.ZERO).at("browser");

        app(viewer).awaitReady("the button", Element.button("Start"), SOON);

        assertThat(marks.toString(StandardCharsets.UTF_8)).as("the marks").contains(RecordingMark.screen("browser"))
                .doesNotContain(RecordingMark.SCREEN);
        assertThat(viewer.file()).as("the recording of this screen").contains(directory.resolve("screen-browser.mkv"));
        assertThat(Viewer.NOBODY.at("browser").file()).as("nobody watches").isEmpty();
    }

    private App app(Viewer viewer) {
        return new App(screen, (event, details) -> saved.add(event + " " + details), directory, viewer, Duration.ofMillis(1));
    }

    private static Element button(String label, int y) {
        return new Element(Element.BUTTON, label, "", new Rectangle(10, y, 20, 10), Set.of(Element.CLICKABLE));
    }

    private static Element disabled(String label) {
        return new Element(Element.BUTTON, label, "", new Rectangle(10, 10, 20, 10), Set.of());
    }

    private static Element field(String label, String value) {
        return new Element(Element.FIELD, label, value, new Rectangle(10, 10, 20, 10), Set.of("editable"));
    }

    /** Shows one look after the other and then stays with the last one. */
    private static final class Screen implements AppUi {

        private final List<List<Element>> looks = new ArrayList<>();

        private final List<String> done = new ArrayList<>();

        private boolean takesText = true;

        /** How many looks fail first. */
        private int unreadable;

        @Override
        public List<Element> elements() throws IOException {
            if (unreadable > 0) {
                unreadable--;
                throw new AppUnreadableException("The app does not answer", new IOException());
            }
            return looks.size() > 1 ? looks.remove(0) : looks.get(0);
        }

        @Override
        public void pointAt(Point point) {
            done.add("point " + point.x + "," + point.y);
        }

        @Override
        public void click() {
            done.add("click");
        }

        @Override
        public void type(String text) {
            done.add("type " + text);
            if (takesText) {
                looks.clear();
                looks.add(List.of(field("", text)));
            }
        }

        @Override
        public void paste(String text) {
            done.add("paste " + text);
            if (takesText) {
                looks.clear();
                looks.add(List.of(field("", text)));
            }
        }

        @Override
        public void turnWheel(int steps) {
            done.add("wheel " + steps);
        }

        @Override
        public void press(String keys) {
            done.add("press " + keys);
        }

        @Override
        public void screenshot(Path file) throws IOException {
            Files.writeString(file, "picture");
        }

        @Override
        public void close() {
            // Nothing was started.
        }
    }
}
