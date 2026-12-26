package org.fuin.provewalk.surface.cli;

import java.util.Map;
import java.util.function.Supplier;
import org.fuin.provewalk.core.Timeline;

/** Keeps the last text of the terminal, as a run does. */
final class TerminalText implements Timeline {

    private Supplier<String> last = () -> "";

    @Override
    public void record(String event, Map<String, ?> details) {
        // Not of interest here.
    }

    @Override
    public void terminal(Supplier<String> text) {
        last = text;
    }

    String text() {
        return last.get();
    }
}
