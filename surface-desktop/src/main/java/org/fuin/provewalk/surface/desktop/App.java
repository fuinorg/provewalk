package org.fuin.provewalk.surface.desktop;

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
import java.util.function.Function;
import java.util.function.Predicate;
import org.fuin.provewalk.core.Timeline;
import org.fuin.provewalk.display.Viewer;
import org.jspecify.annotations.Nullable;

/** A desktop app that a person works with. It waits for what the person waits for, and records where they click. */
public final class App implements AutoCloseable {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.ROOT).withZone(ZoneOffset.UTC);

    /** Something is clicked only if it was at the same place this long before. A dialog moves while it loads. */
    private static final Duration AT_REST = Duration.ofMillis(300);

    private static final String SELECT_ALL = "ctrl+a";

    private final AppUi ui;

    private final Timeline timeline;

    private final Path screenshots;

    private final Viewer viewer;

    private final Duration atRest;

    /**
     * Works with an app that has been started.
     *
     * @param ui The app. It is ended by {@link #close()}.
     * @param timeline Receives what the person does.
     * @param screenshots Directory for pictures of the screen.
     * @param viewer Who watches.
     */
    public App(AppUi ui, Timeline timeline, Path screenshots, Viewer viewer) {
        this(ui, timeline, screenshots, viewer, AT_REST);
    }

    /** With another time between two looks. A stand-in needs none. */
    public App(AppUi ui, Timeline timeline, Path screenshots, Viewer viewer, Duration atRest) {
        this.ui = ui;
        this.timeline = timeline;
        this.screenshots = screenshots;
        this.viewer = viewer;
        this.atRest = atRest;
    }

    /** Waits until the app has started and shows something. The viewer sees its screen from then on. */
    public void awaitReady(String what, Predicate<Element> shown, Duration limit)
            throws IOException, AppFailedException, InterruptedException {
        viewer.waits();
        await(what, shown, limit);
        viewer.turnsToScreen();
        viewer.watches();
    }

    /** The person comes back to the app from somewhere else, such as a terminal. */
    public void comeBack() {
        viewer.turnsToScreen();
        viewer.watches();
    }

    /** Everything the app shows at this moment. */
    public List<Element> elements() throws IOException, AppFailedException, InterruptedException {
        return ui.elements();
    }

    /**
     * Waits until the app shows exactly one such element.
     *
     * @param what Describes it, such as {@code the button "Start"}.
     */
    public Element await(String what, Predicate<Element> wanted, Duration limit)
            throws IOException, AppFailedException, InterruptedException {
        return look(what, limit, elements -> only(elements, wanted));
    }

    /** Waits until the app shows no such element. */
    public void awaitGone(String what, Predicate<Element> unwanted, Duration limit)
            throws IOException, AppFailedException, InterruptedException {
        look(what + " is gone", limit, elements -> elements.stream().noneMatch(unwanted) ? Boolean.TRUE : null);
    }

    /** Clicks the only such element as soon as it stands still. Whether that had an effect, the caller must check. */
    public void click(String what, Predicate<Element> wanted, Duration limit)
            throws IOException, AppFailedException, InterruptedException {
        final @Nullable Rectangle[] before = new Rectangle[1];
        final Element found = look(what + " stands still", limit, elements -> {
            final @Nullable Element element = only(elements, wanted);
            final boolean still = element != null && element.bounds().equals(before[0]);
            before[0] = element == null ? null : element.bounds();
            return still ? element : null;
        });
        final Point point = found.center();
        final Rectangle bounds = found.bounds();
        timeline.record("click", Map.of("control", what, "text", found.label(), "x", point.x, "y", point.y,
                "bounds", List.of(bounds.x, bounds.y, bounds.width, bounds.height)));
        ui.pointAt(point);
        viewer.seesClick(point);
        ui.click();
    }

    /** Clicks a field, replaces what is in it, and waits until it shows the new text. */
    public void fill(String what, Predicate<Element> field, String text, Duration limit)
            throws IOException, AppFailedException, InterruptedException {
        click(what, field, limit);
        ui.press(SELECT_ALL);
        timeline.record("type", Map.of("control", what, "text", text));
        ui.type(text);
        // A field can lose its label once it has a value.
        await(what + " contains \"" + text + "\"",
                element -> element.role().equals(Element.FIELD) && element.value().equals(text), limit);
    }

    /** Leaves a viewer time to read what the app shows. */
    public void read() throws InterruptedException {
        viewer.reads();
    }

    /** The viewer waits, for something that takes long, until {@link #watch()}. */
    public void pause() {
        viewer.waits();
    }

    /** The viewer watches again. */
    public void watch() {
        viewer.watches();
    }

    /** Saves a picture of the screen and names it in the timeline. */
    public Path screenshot(String name) throws IOException, AppFailedException, InterruptedException {
        Files.createDirectories(screenshots);
        final Path file = screenshots.resolve(STAMP.format(Instant.now()) + "-" + name + ".png");
        ui.screenshot(file);
        timeline.record("screenshot", Map.of("file", file.toString()));
        return file;
    }

    /** Ends the app, also after a failure. */
    @Override
    public void close() throws IOException, InterruptedException {
        ui.close();
    }

    private static @Nullable Element only(List<Element> elements, Predicate<Element> wanted) {
        final List<Element> found = elements.stream().filter(wanted).toList();
        return found.size() == 1 ? found.get(0) : null;
    }

    private <T> T look(String what, Duration limit, Function<List<Element>, @Nullable T> answer)
            throws IOException, AppFailedException, InterruptedException {
        final long end = System.nanoTime() + limit.toNanos();
        while (true) {
            final @Nullable T found = answer.apply(ui.elements());
            if (found != null) {
                return found;
            }
            if (System.nanoTime() > end) {
                throw failure(what + ": not seen within " + limit.toSeconds() + " s");
            }
            Thread.sleep(atRest.toMillis());
        }
    }

    /** A picture helps to understand the failure, but its own failure must not hide it. */
    private AppFailedException failure(String message) throws InterruptedException {
        try {
            return new AppFailedException(message + ". Screenshot: " + screenshot("stopped"));
        } catch (IOException | AppFailedException ex) {
            final AppFailedException failure = new AppFailedException(message);
            failure.addSuppressed(ex);
            return failure;
        }
    }
}
