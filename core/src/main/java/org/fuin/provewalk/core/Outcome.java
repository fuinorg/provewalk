package org.fuin.provewalk.core;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** What must be true after a module has acted. Contains at least one expectation. */
public final class Outcome {

    /**
     * One verified statement.
     *
     * @param condition What must hold.
     * @param subject What is verified.
     * @param durability How long it holds.
     * @param limit Time after the action within which the condition must begin to hold; zero means at once.
     */
    public record Expectation(Condition condition, Subject subject, Durability durability, Duration limit) {
    }

    private final List<Expectation> expectations;

    private Outcome(List<Expectation> expectations) {
        this.expectations = List.copyOf(expectations);
    }

    /** Expects a state that is still true later in the journey. */
    public static Outcome lasting(String description, Reading<Boolean> reading) {
        return lasting(Condition.that(description, reading));
    }

    /** Expects a state that is still true later in the journey. */
    public static Outcome lasting(Condition condition) {
        return of(condition, Durability.LASTING);
    }

    /** Expects a state that a later module consumes or changes. */
    public static Outcome temporary(String description, Reading<Boolean> reading) {
        return temporary(Condition.that(description, reading));
    }

    /** Expects a state that a later module consumes or changes. */
    public static Outcome temporary(Condition condition) {
        return of(condition, Durability.TRANSIENT);
    }

    private static Outcome of(Condition condition, Durability durability) {
        return new Outcome(List.of(new Expectation(condition, Subject.WORLD, durability, Duration.ZERO)));
    }

    /** Marks all expectations so far as statements about what a surface shows. */
    public Outcome displayed() {
        return new Outcome(expectations.stream()
                .map(e -> new Expectation(e.condition(), Subject.DISPLAY, e.durability(), e.limit()))
                .toList());
    }

    /** Sets the time limit of all expectations so far. */
    public Outcome within(Duration limit) {
        if (limit.isNegative()) {
            throw new IllegalArgumentException("Negative time limit: " + limit);
        }
        return new Outcome(expectations.stream()
                .map(e -> new Expectation(e.condition(), e.subject(), e.durability(), limit))
                .toList());
    }

    /** Adds the expectations of another outcome, which keep their own time limits. */
    public Outcome and(Outcome other) {
        final List<Expectation> all = new ArrayList<>(expectations);
        all.addAll(other.expectations);
        return new Outcome(all);
    }

    /** All expectations in the order in which they are verified. */
    public List<Expectation> expectations() {
        return expectations;
    }
}
