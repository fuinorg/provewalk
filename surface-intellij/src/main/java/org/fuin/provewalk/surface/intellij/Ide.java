package org.fuin.provewalk.surface.intellij;

import java.awt.Point;
import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.fuin.provewalk.core.Timeline;
import org.fuin.provewalk.display.Viewer;

/**
 * An IDE that a person works with. It waits for what the person waits for, and records where they click. A dialog that
 * nobody expects is never answered: it ends the waiting with a failure.
 */
public final class Ide implements AutoCloseable {

    @FunctionalInterface
    private interface Look {
        boolean holds() throws IdeFailedException, InterruptedException;
    }

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.ROOT).withZone(ZoneOffset.UTC);

    private static final long LOOK_AGAIN_MILLIS = 250;

    /** The main window of an IDE with a project. */
    private static final String WINDOW = "IdeFrameImpl";

    /** Between two background jobs, such as the import of a project and its indexing, the IDE rests for a moment. */
    private static final Duration AT_REST = Duration.ofSeconds(5);

    /** From the first pixel of a text to a place at which a click surely hits it. */
    private static final int INTO_TEXT = 5;

    /** Selects everything in the text field that has the focus. */
    private static final String SELECT_ALL = "$SelectAll";

    private final IdeUi ui;

    private final Timeline timeline;

    private final Path screenshots;

    private final Viewer viewer;

    private final Duration atRest;

    /**
     * Works with an IDE that has been started.
     *
     * @param ui The IDE. It is ended by {@link #close()}.
     * @param timeline Receives what the person does.
     * @param screenshots Directory for pictures of the screen.
     * @param viewer Who watches.
     */
    public Ide(IdeUi ui, Timeline timeline, Path screenshots, Viewer viewer) {
        this(ui, timeline, screenshots, viewer, AT_REST);
    }

    /** With another time that the IDE must have been at rest. A stand-in needs none. */
    public Ide(IdeUi ui, Timeline timeline, Path screenshots, Viewer viewer, Duration atRest) {
        this.ui = ui;
        this.timeline = timeline;
        this.screenshots = screenshots;
        this.viewer = viewer;
        this.atRest = atRest;
    }

    /** Waits until the project is open and the IDE has finished its work in the background. */
    public void awaitReady(Duration limit) throws IdeFailedException, InterruptedException {
        final long start = System.nanoTime();
        final long[] since = {-1};
        if (viewer.file().isPresent()) {
            viewer.waits();
            await("The IDE shows its window", limit, "", () -> !ui.controls(WINDOW).isEmpty());
            viewer.turnsToScreen();
        }
        await("The project is open and the IDE is at rest", limit, "", () -> {
            if (!ui.isReady()) {
                since[0] = -1;
                return false;
            }
            if (since[0] < 0) {
                since[0] = System.nanoTime();
            }
            return System.nanoTime() - since[0] >= atRest.toNanos();
        });
        timeline.record("ide-ready", Map.of("afterMillis", Duration.ofNanos(System.nanoTime() - start).toMillis()));
        viewer.watches();
    }

    /** The person comes back to the IDE from somewhere else, such as a browser. */
    public void comeBack() {
        viewer.turnsToScreen();
        viewer.watches();
    }

    /** Leaves a viewer time to read what the IDE shows. */
    public void read() throws InterruptedException {
        viewer.reads();
    }

    /** Whether the project is open, nothing runs in the background, and no dialog waits. */
    public boolean isReady() throws IdeFailedException, InterruptedException {
        return ui.isReady() && ui.dialogs().isEmpty();
    }

    /** Whether exactly one control with this name is visible. */
    public boolean shows(String control) throws IdeFailedException, InterruptedException {
        return ui.controls(control).size() == 1;
    }

    /** Invokes an action by its identifier. */
    public void invokeAction(String id) throws IdeFailedException, InterruptedException {
        requireNoOtherDialog("");
        timeline.record("ide-action", Map.of("action", id));
        ui.invokeAction(id);
    }

    /** Opens a file in the editor at a line. The first one is 1. What it then shows can be awaited in the editor. */
    public void open(Path file, int line) throws IOException, IdeFailedException, InterruptedException {
        requireNoOtherDialog("");
        timeline.record("ide-open", Map.of("file", String.valueOf(file.getFileName()), "line", line));
        ui.open(file, line);
    }

    /**
     * Invokes an action that opens a dialog. It returns at once, so what the person does next has to wait for a control that
     * only this dialog has. A control named by its class, such as {@code JButton}, says nothing about which dialog it is.
     */
    public void openDialog(String id) throws IdeFailedException, InterruptedException {
        requireNoOtherDialog("");
        timeline.record("ide-action", Map.of("action", id));
        ui.openDialog(id);
    }

    /**
     * Waits until exactly one control with this name is visible and can be used.
     *
     * @throws IdeFailedException It did not appear in time, or a dialog without it did.
     */
    public Control await(String control, Duration limit) throws IdeFailedException, InterruptedException {
        return await(control, limit, "is visible", found -> true);
    }

    /**
     * Waits until the only control with this name shows what a person waits for.
     *
     * @param what Describes the expectation, such as {@code shows a difference}.
     */
    public Control await(String control, Duration limit, String what, Predicate<Control> expected)
            throws IdeFailedException, InterruptedException {
        final Control[] result = new Control[1];
        await("\"" + control + "\" " + what, limit, control, () -> {
            final List<Control> found = ui.controls(control);
            if (found.size() != 1 || !found.get(0).enabled() || !expected.test(found.get(0))) {
                return false;
            }
            result[0] = found.get(0);
            return true;
        });
        return result[0];
    }

    /** Waits until no control with this name is visible. */
    public void awaitGone(String control, Duration limit) throws IdeFailedException, InterruptedException {
        await("\"" + control + "\" is gone", limit, control, () -> ui.controls(control).isEmpty());
    }

    /** The rows a tree shows. */
    public List<Row> rows(String tree) throws IdeFailedException, InterruptedException {
        return ui.rows(tree);
    }

    /** Clicks a control as soon as it can be used. */
    public void click(String control, Duration limit) throws IdeFailedException, InterruptedException {
        final Control found = await(control, limit);
        click(control, found.text(), found.center(), found.bounds());
    }

    /** Clicks the only row that a person is looking for, as soon as the tree shows it. */
    public void clickRow(String tree, Duration limit, String what, Predicate<Row> wanted)
            throws IdeFailedException, InterruptedException {
        final Row[] result = new Row[1];
        await("\"" + tree + "\" shows " + what, limit, tree, () -> {
            if (ui.controls(tree).size() != 1) {
                return false;
            }
            final List<Row> found = ui.rows(tree).stream().filter(wanted).toList();
            if (found.size() > 1) {
                throw new IdeFailedException("\"" + tree + "\" shows " + what + " more than once: " + found);
            }
            if (found.isEmpty()) {
                return false;
            }
            result[0] = found.get(0);
            return true;
        });
        final Control control = await(tree, limit);
        click(tree, result[0].text(), ui.show(tree, result[0]), control.bounds());
    }

    /** Opens the rows of a tree until the one is shown that a person is looking for. It can appear in a closed one. */
    public void unfold(String tree, Duration limit, String what, Predicate<Row> wanted)
            throws IdeFailedException, InterruptedException {
        await("\"" + tree + "\" has " + what, limit, tree, () -> {
            if (ui.controls(tree).size() != 1) {
                return false;
            }
            if (ui.rows(tree).stream().anyMatch(wanted)) {
                return true;
            }
            ui.expand(tree);
            return false;
        });
    }

    /** Clicks a piece of text as soon as the control shows it, such as a label in a table. */
    public void clickText(String control, String text, Duration limit) throws IdeFailedException, InterruptedException {
        final Control found = await(control, limit, "shows \"" + text + "\"", shown -> at(shown, text).isPresent());
        final Point point = at(found, text).orElseThrow();
        point.translate(INTO_TEXT, 0);
        click(control, text, point, found.bounds());
    }

    /**
     * Clicks a text field, replaces what is in it, and waits until it shows the new text.
     *
     * @param text At least one character: without a key, the old text would stay.
     */
    public void fill(String control, String text, Duration limit) throws IdeFailedException, InterruptedException {
        if (text.isEmpty()) {
            throw new IllegalArgumentException("There is nothing to type into " + control);
        }
        click(control, limit);
        // The field can be in a dialog, which the click has already accepted.
        ui.invokeAction(SELECT_ALL);
        timeline.record("type", Map.of("control", control, "text", text));
        ui.type(text);
        await(control, limit, "contains \"" + text + "\"", shown -> shown.text().equals(text));
    }

    private static Optional<Point> at(Control control, String text) {
        return control.texts().stream().filter(piece -> piece.text().equals(text)).map(Control.Text::at)
                .filter(control.bounds()::contains).findFirst();
    }

    /** Saves a picture of the screen and names it in the timeline. */
    public Path screenshot(String name) throws IOException, IdeFailedException, InterruptedException {
        Files.createDirectories(screenshots);
        final Path file = screenshots.resolve(STAMP.format(Instant.now()) + "-" + name + ".png");
        ui.screenshot(file);
        timeline.record("screenshot", Map.of("file", file.toString()));
        return file;
    }

    /** Ends the IDE, also after a failure. */
    @Override
    public void close() throws IOException, InterruptedException {
        ui.close();
    }

    private void click(String control, String text, Point point, Rectangle bounds)
            throws IdeFailedException, InterruptedException {
        timeline.record("click", Map.of("control", control, "text", text, "x", point.x, "y", point.y,
                "bounds", List.of(bounds.x, bounds.y, bounds.width, bounds.height)));
        ui.pointAt(point);
        viewer.seesClick(point);
        ui.click(point);
    }

    /** @param control The only control for which a dialog may be open, or empty. */
    private void await(String what, Duration limit, String control, Look look)
            throws IdeFailedException, InterruptedException {
        final long end = System.nanoTime() + limit.toNanos();
        while (true) {
            requireNoOtherDialog(control);
            if (look.holds()) {
                return;
            }
            if (System.nanoTime() > end) {
                throw failure(what + ": does not hold after " + limit.toSeconds() + " s");
            }
            Thread.sleep(LOOK_AGAIN_MILLIS);
        }
    }

    private void requireNoOtherDialog(String control) throws IdeFailedException, InterruptedException {
        for (final Dialog dialog : ui.dialogs()) {
            if (!dialog.controls().contains(control)) {
                throw failure("An unexpected dialog is open and was not answered: " + dialog);
            }
        }
    }

    /** A picture helps to understand the failure, but its own failure must not hide it. */
    private IdeFailedException failure(String message) throws InterruptedException {
        try {
            return new IdeFailedException(message + ". Screenshot: " + screenshot("stopped"));
        } catch (IOException | IdeFailedException ex) {
            final IdeFailedException failure = new IdeFailedException(message);
            failure.addSuppressed(ex);
            return failure;
        }
    }
}
