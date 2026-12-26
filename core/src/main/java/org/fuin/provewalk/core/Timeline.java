package org.fuin.provewalk.core;

import java.time.Instant;
import java.util.Map;
import java.util.function.Supplier;

/** Record of what happened when. Surfaces add what they do, such as a click or a typed command. */
public interface Timeline {

    /**
     * Records an event of the running module at the current time.
     *
     * @param event Kind of event, such as {@code click}.
     * @param details Further fields. The names {@code at}, {@code module}, and {@code event} are reserved.
     */
    void record(String event, Map<String, ?> details);

    /**
     * Records a process the running module has started. It can outlive the runner, so a run is neither resumed nor cleaned
     * up while one of its recorded processes is alive.
     */
    default void process(ProcessHandle process) {
        // The start time tells the process from a later one with the same number.
        record("process", Map.of("pid", process.pid(),
                "started", process.info().startInstant().map(Instant::toString).orElse("")));
    }

    /**
     * Says that the running module works at a terminal now. If the run stops, what the terminal used last shows at that moment
     * is saved beside the timeline.
     *
     * @param text Gives the text whenever it is asked, also after the terminal is closed: without control sequences, and
     *     without a secret that was typed.
     */
    default void terminal(Supplier<String> text) {
        // Only a run saves it.
    }

    /** Records an event without further fields. */
    default void record(String event) {
        record(event, Map.of());
    }
}
