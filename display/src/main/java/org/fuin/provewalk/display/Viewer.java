package org.fuin.provewalk.display;

import java.awt.Point;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.fuin.provewalk.core.RecordingMark;

/** Who watches a program with windows: somebody who later sees the recording of its screen, or nobody. */
public final class Viewer {

    /** Nobody watches: nothing is recorded, and no time is lost. */
    public static final Viewer NOBODY = new Viewer(Optional.empty(), Duration.ZERO, Duration.ZERO);

    private record Recording(PrintStream marks, Path file) {
    }

    private final Optional<Recording> recording;

    private final Duration aiming;

    private final Duration reading;

    private Viewer(Optional<Recording> recording, Duration aiming, Duration reading) {
        this.recording = recording;
        this.aiming = aiming;
        this.reading = reading;
    }

    /**
     * Somebody who sees a recording.
     *
     * @param marks The terminal of the presentation. It is recorded as well and receives the {@link RecordingMark}s.
     * @param file Receives the recording of the screen. Its times are those of the clock.
     * @param aiming Time between reaching a control and clicking it.
     * @param reading Time for something to read.
     */
    public static Viewer of(PrintStream marks, Path file, Duration aiming, Duration reading) {
        return new Viewer(Optional.of(new Recording(marks, file)), aiming, reading);
    }

    /** Receives the recording of the screen. Empty if nobody watches. */
    public Optional<Path> file() {
        return recording.map(Recording::file);
    }

    /** They see the screen from now on. */
    public void turnsToScreen() {
        mark(RecordingMark.SCREEN);
    }

    /** They wait from now on. */
    public void waits() {
        mark(RecordingMark.WAITING);
    }

    /** There is something to see from now on. */
    public void watches() {
        mark(RecordingMark.WATCHING);
    }

    /** They need time to read. */
    public void reads() throws InterruptedException {
        Thread.sleep(reading.toMillis());
    }

    /** The pointer has reached a place and clicks there after a moment. */
    public void seesClick(Point point) throws InterruptedException {
        Thread.sleep(aiming.toMillis());
        mark(RecordingMark.click(point.x, point.y));
    }

    private void mark(String mark) {
        recording.ifPresent(present -> {
            present.marks().print(mark);
            present.marks().flush();
        });
    }
}
