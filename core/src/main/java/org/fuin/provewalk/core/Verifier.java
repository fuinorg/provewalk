package org.fuin.provewalk.core;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/** Reads the states that modules need and produce, and waits for them. */
final class Verifier {

    /** Short compared with any action, and long enough not to load the product with readings. */
    private static final Duration POLL_INTERVAL = Duration.ofMillis(250);

    /** A product may fail to answer for a moment. If it fails in the same way again and again, waiting does not help. */
    private static final int MOST_EQUAL_FAILURES = 10;

    private static final Duration PROGRESS_INTERVAL = Duration.ofMinutes(1);

    private final RunListener listener;

    private final Ticker ticker;

    Verifier(RunListener listener, Ticker ticker) {
        this.listener = listener;
        this.ticker = ticker;
    }

    /** Reads every condition of an entry once. */
    void requireEntry(Entry entry) throws ModuleFailedException, InterruptedException {
        final List<Condition.Mismatch> missing = new ArrayList<>();
        for (final Condition condition : entry.conditions()) {
            condition.check().ifPresent(missing::add);
        }
        if (!missing.isEmpty()) {
            throw new ModuleFailedException(
                    "Entry is missing: "
                            + missing.stream().map(Condition.Mismatch::reason).collect(Collectors.joining("; ")),
                    missing.stream().map(Condition.Mismatch::failure).filter(Objects::nonNull).findFirst().orElse(null));
        }
    }

    /** Waits until every expectation holds, each within its own limit. */
    void verify(Call call, Outcome outcome) throws ModuleFailedException, InterruptedException {
        final long start = ticker.nanos();
        Duration nextProgress = PROGRESS_INTERVAL;
        for (final Outcome.Expectation expectation : outcome.expectations()) {
            String lastFailure = "";
            int equalFailures = 0;
            while (true) {
                // Taken before the reading: a slow reading still gets a last one after the limit.
                final Duration elapsed = ticker.since(start);
                final Optional<Condition.Mismatch> checked = expectation.condition().check();
                if (checked.isEmpty()) {
                    break;
                }
                final Condition.Mismatch mismatch = checked.get();
                if (mismatch.failure() == null) {
                    equalFailures = 0;
                } else {
                    equalFailures = mismatch.reason().equals(lastFailure) ? equalFailures + 1 : 1;
                    lastFailure = mismatch.reason();
                }
                final Duration left = expectation.limit().minus(elapsed);
                if (!left.isPositive() || equalFailures == MOST_EQUAL_FAILURES) {
                    throw new ModuleFailedException(mismatch.reason()
                            + (expectation.limit().isZero() ? "" : " (waited " + elapsed.toMillis() + " ms)"),
                            mismatch.failure());
                }
                if (elapsed.compareTo(nextProgress) >= 0) {
                    listener.moduleWaiting(call, mismatch.reason(), elapsed);
                    nextProgress = elapsed.plus(PROGRESS_INTERVAL);
                }
                ticker.sleep(left.compareTo(POLL_INTERVAL) < 0 ? left : POLL_INTERVAL);
            }
        }
    }

    /** Says which lasting expectation does not hold now. */
    static Optional<String> lost(Outcome outcome) throws InterruptedException {
        for (final Outcome.Expectation expectation : outcome.expectations()) {
            if (expectation.durability() == Durability.LASTING) {
                final Optional<Condition.Mismatch> mismatch = expectation.condition().check();
                if (mismatch.isPresent()) {
                    return mismatch.map(Condition.Mismatch::reason);
                }
            }
        }
        return Optional.empty();
    }
}
