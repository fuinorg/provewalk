package org.fuin.provewalk.core;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** A described state that is read from the outside and either holds or does not. */
public final class Condition {

    /**
     * Why a condition does not hold.
     *
     * @param reason What was expected and what was found, or why nothing could be read.
     * @param failure Why the state could not be read, or {@code null} if it was read.
     */
    record Mismatch(String reason, @Nullable Throwable failure) {
    }

    private final String description;

    private final Reading<Optional<String>> mismatch;

    private Condition(String description, Reading<Optional<String>> mismatch) {
        this.description = description;
        this.mismatch = mismatch;
    }

    /** Holds when the reading returns {@code true}. */
    public static Condition that(String description, Reading<Boolean> reading) {
        return new Condition(description, () -> reading.read() ? Optional.empty() : Optional.of("does not hold"));
    }

    /** Holds when the reading returns the expected value. A mismatch names both values. */
    public static <T> Condition equal(String description, T expected, Reading<? extends @Nullable T> actual) {
        return new Condition(description, () -> {
            final Object value = actual.read();
            return expected.equals(value)
                    ? Optional.empty()
                    : Optional.of("expected " + expected + " but was " + value);
        });
    }

    /** What the condition states. */
    public String description() {
        return description;
    }

    /** Reads the state once and returns why the condition does not hold, or empty if it holds. */
    Optional<Mismatch> check() throws InterruptedException {
        try {
            return mismatch.read().map(reason -> new Mismatch(description + ": " + reason, null));
        } catch (InterruptedException ex) {
            throw ex;
        } catch (Exception | AssertionError ex) {
            return Optional.of(new Mismatch(description + ": could not be read: " + ex, ex));
        }
    }
}
