package org.fuin.provewalk.core;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** One run of one variant. */
final class VariantRun {

    /** Short compared with any action, and long enough not to load the product with readings. */
    private static final Duration POLL_INTERVAL = Duration.ofMillis(250);

    private static final Duration PROGRESS_INTERVAL = Duration.ofMinutes(1);

    /** Ends the running module; never leaves this class. */
    private static final class ModuleFailed extends Exception {

        private static final long serialVersionUID = 1L;

        private ModuleFailed(String reason) {
            super(reason);
        }
    }

    private final RunFiles files;

    private final Journey journey;

    private final Variant variant;

    private final Bindings bindings;

    private final Bindings.OpenSurfaces surfaces;

    private final JsonTimeline timeline;

    private final RunListener listener;

    private final Ticker ticker;

    private final List<Checkpoint.Completed> completed = new ArrayList<>();

    private final Map<String, String> results = new LinkedHashMap<>();

    private Map<String, String> ownResults = new LinkedHashMap<>();

    private Phase phase = Phase.ENTRY;

    private boolean interrupted;

    VariantRun(RunFiles files, Journey journey, Variant variant, Bindings bindings, JsonTimeline timeline,
            RunListener listener, Ticker ticker) {
        this.files = files;
        this.journey = journey;
        this.variant = variant;
        this.bindings = bindings;
        this.surfaces = bindings.open(timeline);
        this.timeline = timeline;
        this.listener = listener;
        this.ticker = ticker;
    }

    RunResult play() {
        try {
            listener.runStarted(files.run(), journey, variant);
            final List<RunResult.Passed> passed = new ArrayList<>();
            Optional<RunResult.Stop> stop = Optional.empty();
            for (final Call call : variant.calls()) {
                final long start = ticker.nanos();
                stop = play(call);
                if (stop.isPresent()) {
                    break;
                }
                final Duration duration = ticker.since(start);
                passed.add(new RunResult.Passed(call, duration));
                listener.modulePassed(call, duration);
            }
            if (stop.isEmpty()) {
                save(RunStatus.PASSED, null, null);
            }
            final RunResult result = new RunResult(files, variant, passed, stop);
            listener.runEnded(result);
            return result;
        } finally {
            // Only now: an interrupted thread could no longer write the checkpoint.
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private Optional<RunResult.Stop> play(Call call) {
        ownResults = new LinkedHashMap<>();
        timeline.enter(call.moduleId());
        listener.moduleStarted(call);
        final Context context = new Context(call, results, bindings, surfaces, timeline,
                (name, value) -> saveResult(call, name, value));
        try {
            enter(call, Phase.ENTRY);
            requireEntry(call.module().entry(context));
            enter(call, Phase.ACTION);
            call.module().act(context);
            enter(call, Phase.OUTCOME);
            verify(call, call.module().outcome(context));
        } catch (ModuleFailed ex) {
            return Optional.of(stop(call, String.valueOf(ex.getMessage()), null));
        } catch (InterruptedException ex) {
            interrupted = true;
            return Optional.of(stop(call, "The run was interrupted", ex));
        } catch (Exception | AssertionError ex) {
            return Optional.of(stop(call, ex.toString(), ex));
        }
        completed.add(new Checkpoint.Completed(call.moduleId(), call.step(), ownResults));
        results.putAll(ownResults);
        save(RunStatus.RUNNING, null, null);
        timeline.record("passed");
        return Optional.empty();
    }

    /** Saves the phase before it begins, so that a crash shows whether the action may have happened. */
    private void enter(Call call, Phase next) {
        phase = next;
        saveCurrent(call);
        timeline.record(next.name().toLowerCase(Locale.ROOT));
    }

    private void requireEntry(Entry entry) throws ModuleFailed, InterruptedException {
        final List<String> missing = new ArrayList<>();
        for (final Condition condition : entry.conditions()) {
            condition.check().ifPresent(missing::add);
        }
        if (!missing.isEmpty()) {
            throw new ModuleFailed("Entry is missing: " + String.join("; ", missing));
        }
    }

    private void verify(Call call, Outcome outcome) throws ModuleFailed, InterruptedException {
        final long start = ticker.nanos();
        Duration nextProgress = PROGRESS_INTERVAL;
        for (final Outcome.Expectation expectation : outcome.expectations()) {
            while (true) {
                // Taken before the reading: a slow reading still gets a last one after the limit.
                final Duration elapsed = ticker.since(start);
                final Optional<String> mismatch = expectation.condition().check();
                if (mismatch.isEmpty()) {
                    break;
                }
                final Duration left = expectation.limit().minus(elapsed);
                if (!left.isPositive()) {
                    throw new ModuleFailed(mismatch.get()
                            + (expectation.limit().isZero() ? "" : " (waited " + elapsed.toMillis() + " ms)"));
                }
                if (elapsed.compareTo(nextProgress) >= 0) {
                    listener.moduleWaiting(call, mismatch.get(), elapsed);
                    nextProgress = elapsed.plus(PROGRESS_INTERVAL);
                }
                ticker.sleep(left.compareTo(POLL_INTERVAL) < 0 ? left : POLL_INTERVAL);
            }
        }
    }

    private void saveResult(Call call, String name, String value) {
        if (phase == Phase.ENTRY) {
            throw new IllegalStateException("A module has no results before it acts: \"" + name + "\"");
        }
        if (!value.equals(ownResults.put(name, value))) {
            saveCurrent(call);
        }
    }

    private RunResult.Stop stop(Call call, String reason, @Nullable Throwable cause) {
        save(RunStatus.STOPPED, null,
                new Checkpoint.Stopped(call.moduleId(), call.step(), phase, reason, ownResults));
        timeline.record("stopped", Map.of("phase", phase, "reason", reason));
        return new RunResult.Stop(call, phase, reason, Optional.ofNullable(cause));
    }

    private void saveCurrent(Call call) {
        save(RunStatus.RUNNING, new Checkpoint.Current(call.moduleId(), call.step(), phase, ownResults), null);
    }

    private void save(RunStatus status, Checkpoint.@Nullable Current current, Checkpoint.@Nullable Stopped stopped) {
        files.write(new Checkpoint(files.run(), journey.id(), variant.values(), status, completed, current, stopped));
    }
}
