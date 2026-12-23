package org.fuin.provewalk.core;

import java.util.Map;

/** Record of what happened when. Surfaces add what they do, such as a click or a typed command. */
public interface Timeline {

    /**
     * Records an event of the running module at the current time.
     *
     * @param event Kind of event, such as {@code click}.
     * @param details Further fields. The names {@code at}, {@code module}, and {@code event} are reserved.
     */
    void record(String event, Map<String, ?> details);

    /** Records an event without further fields. */
    default void record(String event) {
        record(event, Map.of());
    }
}
