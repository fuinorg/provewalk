package org.fuin.provewalk.core;

import java.util.ArrayList;
import java.util.List;

/** The state a module needs before it can act. */
public final class Entry {

    private final List<Condition> conditions;

    private Entry(List<Condition> conditions) {
        this.conditions = List.copyOf(conditions);
    }

    /** States explicitly that the module needs nothing. */
    public static Entry none() {
        return new Entry(List.of());
    }

    /** Requires that the reading returns {@code true}. */
    public static Entry require(String description, Reading<Boolean> reading) {
        return require(Condition.that(description, reading));
    }

    /** Requires a condition. */
    public static Entry require(Condition condition) {
        return new Entry(List.of(condition));
    }

    /** Requires a further condition. */
    public Entry and(Condition condition) {
        final List<Condition> all = new ArrayList<>(conditions);
        all.add(condition);
        return new Entry(all);
    }

    /** All conditions that must hold. */
    public List<Condition> conditions() {
        return conditions;
    }
}
