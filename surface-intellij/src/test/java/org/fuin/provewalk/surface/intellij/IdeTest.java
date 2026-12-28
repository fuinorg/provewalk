package org.fuin.provewalk.surface.intellij;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Point;
import java.awt.Rectangle;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IdeTest {

    private static final Duration SOON = Duration.ofSeconds(5);

    private static final Duration NEVER = Duration.ofMillis(300);

    @TempDir
    private Path directory;

    private final List<String> events = new ArrayList<>();

    private final Screen screen = new Screen();

    private Ide ide;

    @BeforeEach
    void open() {
        ide = new Ide(screen, (event, details) -> events.add(event + " " + details.get("x") + "," + details.get("y")),
                directory, Viewer.NOBODY, Duration.ofMillis(600));
    }

    @Test
    void tellsARecordingWhatTheViewerSees() throws Exception {
        final ByteArrayOutputStream marks = new ByteArrayOutputStream();
        final Viewer viewer = Viewer.of(new PrintStream(marks, true, StandardCharsets.UTF_8), directory.resolve("screen.mkv"),
                Duration.ZERO, Duration.ZERO);
        final Ide watched = new Ide(screen, (event, details) -> { }, directory, viewer, Duration.ZERO);

        watched.awaitReady(SOON);
        watched.click("ok", SOON);
        watched.comeBack();

        assertThat(marks.toString(StandardCharsets.UTF_8)).as("it waits, sees the screen, then the click, and comes back").isEqualTo(
                RecordingMark.WAITING + RecordingMark.SCREEN + RecordingMark.WATCHING + RecordingMark.click(120, 210)
                        + RecordingMark.SCREEN + RecordingMark.WATCHING);
        assertThat(screen.pointed).as("the pointer moves first").containsExactlyElementsOf(screen.clicks);
    }

    @Test
    void waitsUntilAControlCanBeUsedAndRecordsTheClick() throws Exception {
        screen.enabledAfter = 3;

        ide.click("ok", SOON);

        assertThat(screen.looks).as("how often it looked").isGreaterThanOrEqualTo(3);
        assertThat(screen.clicks).as("the middle of the button").containsExactly(new Point(120, 210));
        assertThat(events).as("for the pointer of a video").containsExactly("click 120,210");
    }

    @Test
    void neverAnswersAnUnexpectedDialog() {
        screen.dialogs.add(new Dialog("Sure?", Set.of("other"), List.of("Really?")));

        assertThatThrownBy(() -> ide.click("ok", SOON)).as("what is asked").isInstanceOf(IdeFailedException.class)
                .hasMessageContaining("\"Sure?\": Really?").hasMessageContaining("stopped.png");
        assertThatThrownBy(() -> ide.invokeAction("Any")).as("an action behind the dialog")
                .isInstanceOf(IdeFailedException.class);

        assertThat(screen.clicks).as("clicks").isEmpty();
        assertThat(directory).as("a picture of the dialog").isDirectoryContaining("glob:**-stopped.png");
    }

    @Test
    void usesTheDialogThatHasTheControl() throws Exception {
        screen.dialogs.add(new Dialog("Approve", Set.of("ok"), List.of()));

        ide.click("ok", SOON);

        assertThat(screen.clicks).as("clicks").hasSize(1);
    }

    @Test
    void saysWhatDidNotAppear() {
        assertThatThrownBy(() -> ide.await("missing", NEVER)).as("the control").isInstanceOf(IdeFailedException.class)
                .hasMessageContaining("\"missing\" is visible: does not hold");
    }

    @Test
    void doesNotChooseBetweenTwoRows() {
        assertThatThrownBy(() -> ide.clickRow("tree", SOON, "a file", row -> true)).as("both rows")
                .isInstanceOf(IdeFailedException.class).hasMessageContaining("more than once");

        assertThat(screen.clicks).as("clicks").isEmpty();
    }

    @Test
    void clicksARowAndAPieceOfText() throws Exception {
        ide.clickRow("tree", SOON, "b", row -> row.text().equals("b"));
        ide.clickText("ok", "OK", SOON);

        assertThat(screen.clicks).as("the row, and just inside the text").containsExactly(new Point(0, 1), new Point(107, 208));
    }

    @Test
    void replacesWhatIsInAField() throws Exception {
        screen.field = "old";

        ide.fill("field", "new", SOON);

        assertThat(screen.field).as("text of the field").isEqualTo("new");
        assertThat(screen.clicks).as("clicks into the field").hasSize(1);
        assertThat(events).as("for the video").containsExactly("click 120,210", "type null,null");
    }

    @Test
    void worksInADialogThatItHasOpened() throws Exception {
        ide.openDialog("Question");
        ide.fill("field", "new", SOON);

        assertThat(screen.field).as("text of the field in the dialog").isEqualTo("new");
        assertThatThrownBy(() -> ide.openDialog("Question")).as("a second one behind it").isInstanceOf(IdeFailedException.class);
    }

    @Test
    void refusesToFillAFieldWithNothing() {
        assertThatThrownBy(() -> ide.fill("field", "", SOON)).as("the empty text").isInstanceOf(IllegalArgumentException.class);
        assertThat(screen.clicks).as("clicks").isEmpty();
    }

    @Test
    void noticesThatAFieldDidNotTakeTheText() {
        screen.readOnly = true;

        assertThatThrownBy(() -> ide.fill("field", "new", NEVER)).as("the field").isInstanceOf(IdeFailedException.class)
                .hasMessageContaining("contains \"new\": does not hold");
    }

    @Test
    void opensRowsUntilTheWantedOneAppears() throws Exception {
        ide.unfold("tree", SOON, "c", row -> row.text().equals("c"));

        assertThat(screen.expansions).as("the row was added after the first try").isEqualTo(2);
    }

    @Test
    void isReadyOnlyAfterARest() throws Exception {
        // It rests between two jobs, but not for long enough.
        screen.ready.addAll(List.of(false, true, false));

        ide.awaitReady(SOON);

        assertThat(screen.readyLooks).as("looks until the rest was long enough").isGreaterThanOrEqualTo(6);
    }

    /** Shows a button and a tree with two rows. */
    private static final class Screen implements IdeUi {

        private final List<Dialog> dialogs = new ArrayList<>();

        private final List<Point> clicks = new ArrayList<>();

        private final List<Point> pointed = new ArrayList<>();

        private final List<Boolean> ready = new ArrayList<>();

        private int readyLooks;

        private int expansions;

        private int looks;

        private int enabledAfter;

        private String field = "";

        private boolean selected;

        private boolean readOnly;

        @Override
        public boolean isReady() {
            readyLooks++;
            return ready.isEmpty() || ready.remove(0);
        }

        @Override
        public List<Dialog> dialogs() {
            return dialogs;
        }

        @Override
        public List<Control> controls(String name) {
            looks++;
            if (name.equals("field")) {
                return List.of(new Control(name, true, List.of(new Control.Text(field, new Point(102, 208))),
                        new Rectangle(100, 200, 40, 20)));
            }
            return name.equals("missing") ? List.of() : List.of(new Control(name, looks >= enabledAfter,
                    List.of(new Control.Text("OK", new Point(102, 208))), new Rectangle(100, 200, 40, 20)));
        }

        @Override
        public List<Row> rows(String tree) {
            final List<Row> rows = new ArrayList<>(List.of(new Row(0, List.of("a")), new Row(1, List.of("a", "b"))));
            if (expansions == 2) {
                rows.add(new Row(2, List.of("a", "c")));
            }
            return rows;
        }

        @Override
        public void expand(String tree) {
            expansions++;
        }

        @Override
        public Point show(String tree, Row row) {
            return new Point(0, row.number());
        }

        @Override
        public void invokeAction(String id) {
            selected = id.equals("$SelectAll");
        }

        @Override
        public void openDialog(String id) {
            dialogs.add(new Dialog(id, Set.of("field"), List.of()));
        }

        @Override
        public void open(Path file, int line) {
            field = file + ":" + line;
        }

        @Override
        public void pointAt(Point point) {
            pointed.add(point);
        }

        @Override
        public void click(Point point) {
            clicks.add(point);
        }

        @Override
        public void type(String text) {
            if (!readOnly) {
                field = selected ? text : field + text;
            }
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
