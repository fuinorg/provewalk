package org.fuin.provewalk.core;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** One run of one variant. */
final class VariantRun {

    /** Short compared with any action, and long enough not to load the product with readings. */
    private static final Duration POLL_INTERVAL = Duration.ofMillis(250);

    /** A product may fail to answer for a moment. If it fails in the same way again and again, waiting does not help. */
    private static final int MOST_EQUAL_FAILURES = 10;

    private static final Duration PROGRESS_INTERVAL = Duration.ofMinutes(1);

    /** Ends the running module; never leaves this class. */
    private static final class ModuleFailed extends Exception {

        private static final long serialVersionUID = 1L;

        private ModuleFailed(String reason, @Nullable Throwable cause) {
            super(reason, cause);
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

    /** A set, because a module that acts again registers the same things again. */
    private final Set<Checkpoint.Resource> created = new LinkedHashSet<>();

    private Map<String, String> ownResults = new LinkedHashMap<>();

    private Phase phase = Phase.ENTRY;

    private boolean interrupted;

    private boolean resumed;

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
        return play(0, Optional.empty());
    }

    RunResult resume(Checkpoint saved) throws InterruptedException, RunRefusedException {
        final int from = recheck(saved.completed());
        created.addAll(saved.created());
        resumed = true;
        timeline.record("resumed");
        // After a rewind, the module at which the run ended is reached again in the normal way.
        return play(from, from < saved.completed().size() ? Optional.empty()
                : saved.interrupted().filter(module -> module.phase() != Phase.ENTRY));
    }

    /** Takes over completed modules as long as their lasting outcomes hold, and returns where to continue. */
    private int recheck(List<Checkpoint.Completed> before) throws InterruptedException, RunRefusedException {
        for (int i = 0; i < before.size(); i++) {
            final Call call = variant.calls().get(i);
            final Optional<String> lost = lost(call);
            if (lost.isPresent()) {
                if (call.module().kind() == ModuleKind.ENVIRONMENT) {
                    throw new RunRefusedException("The environment is no longer as the run left it. Restore it and"
                            + " resume again, or start over: \"" + call.step() + "\": " + lost.get());
                }
                listener.moduleRechecked(call, "runs again: " + lost.get());
                return i;
            }
            completed.add(before.get(i));
            results.putAll(before.get(i).results());
            listener.moduleRechecked(call, "kept");
        }
        return before.size();
    }

    /** Says which lasting outcome of a completed module no longer holds. */
    private Optional<String> lost(Call call) throws InterruptedException {
        final Outcome outcome;
        try {
            outcome = call.module().outcome(context(call));
        } catch (InterruptedException ex) {
            throw ex;
        } catch (Exception | AssertionError ex) {
            return Optional.of("The outcome could not be determined: " + ex);
        }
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

    /**
     * Plays the modules from a position on.
     *
     * @param acted The first of them, if it may have acted before the run was resumed.
     */
    private RunResult play(int from, Optional<Checkpoint.Current> acted) {
        try {
            listener.runStarted(files.run(), journey, variant);
            final List<RunResult.Passed> passed = new ArrayList<>();
            Optional<RunResult.Stop> stop = Optional.empty();
            for (int i = from; i < variant.calls().size(); i++) {
                final Call call = variant.calls().get(i);
                final long start = ticker.nanos();
                stop = play(call, i == from ? acted : Optional.empty());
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
            final RunResult result = new RunResult(files, variant, resumed, passed, stop);
            listener.runEnded(result);
            return result;
        } finally {
            // Only now: an interrupted thread could no longer write the checkpoint.
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private Context context(Call call) {
        return new Context(call, results, bindings, surfaces, timeline,
                (name, value) -> saveResult(call, name, value), resource -> register(call, resource));
    }

    private Optional<RunResult.Stop> play(Call call, Optional<Checkpoint.Current> acted) {
        ownResults = new LinkedHashMap<>(acted.map(Checkpoint.Current::results).orElse(Map.of()));
        timeline.enter(call.moduleId());
        listener.moduleStarted(call);
        final Context context = context(call);
        try {
            if (acted.isEmpty() || !alreadyDone(call, context)) {
                ownResults = new LinkedHashMap<>();
                enter(call, Phase.ENTRY);
                requireEntry(call.module().entry(context));
                enter(call, Phase.ACTION);
                call.module().act(context);
                enter(call, Phase.OUTCOME);
                verify(call, call.module().outcome(context));
            }
        } catch (ModuleFailed ex) {
            return Optional.of(stop(call, String.valueOf(ex.getMessage()), ex.getCause()));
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

    /**
     * Whether a module that may have acted before the run was resumed has reached its outcome.
     *
     * @return {@code false} if it is safe to act again.
     * @throws ModuleFailed The outcome is missing, and acting again is not safe.
     */
    private boolean alreadyDone(Call call, Context context) throws Exception {
        if (call.module().kind() == ModuleKind.WAIT) {
            return false;
        }
        // Stays the phase until it is clear that the module may act again: the next resume must ask the same question.
        enter(call, Phase.OUTCOME);
        final String missing;
        final @Nullable Throwable cause;
        try {
            verify(call, call.module().outcome(context));
            listener.moduleRechecked(call, "had already reached its outcome and does not act again");
            return true;
        } catch (InterruptedException ex) {
            throw ex;
        } catch (ModuleFailed ex) {
            missing = String.valueOf(ex.getMessage());
            cause = ex.getCause();
        } catch (Exception | AssertionError ex) {
            missing = ex.toString();
            cause = ex;
        }
        if (!call.module().repeatable()) {
            throw new ModuleFailed("The module may have acted before, but its outcome is missing, and acting again is not"
                    + " known to be safe. Complete the action by hand and resume, or clean up and start over: " + missing, cause);
        }
        try {
            requireEntry(call.module().entry(context));
        } catch (ModuleFailed ex) {
            throw new ModuleFailed("The module cannot act again: " + ex.getMessage() + "; its outcome is missing: "
                    + missing, ex.getCause() == null ? cause : ex.getCause());
        }
        listener.moduleRechecked(call, "acts again: " + missing);
        return false;
    }

    /** Saves the phase before it begins, so that a crash shows whether the action may have happened. */
    private void enter(Call call, Phase next) {
        phase = next;
        saveCurrent(call);
        timeline.record(next.name().toLowerCase(Locale.ROOT));
    }

    private void requireEntry(Entry entry) throws ModuleFailed, InterruptedException {
        final List<Condition.Mismatch> missing = new ArrayList<>();
        for (final Condition condition : entry.conditions()) {
            condition.check().ifPresent(missing::add);
        }
        if (!missing.isEmpty()) {
            throw new ModuleFailed(
                    "Entry is missing: "
                            + missing.stream().map(Condition.Mismatch::reason).collect(Collectors.joining("; ")),
                    missing.stream().map(Condition.Mismatch::failure).filter(Objects::nonNull).findFirst().orElse(null));
        }
    }

    private void verify(Call call, Outcome outcome) throws ModuleFailed, InterruptedException {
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
                    throw new ModuleFailed(mismatch.reason()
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

    private void saveResult(Call call, String name, String value) {
        if (phase == Phase.ENTRY) {
            throw new IllegalStateException("A module has no results before it acts: \"" + name + "\"");
        }
        if (!value.equals(ownResults.put(name, value))) {
            saveCurrent(call);
        }
    }

    private void register(Call call, Checkpoint.Resource resource) {
        if (phase != Phase.ACTION) {
            throw new IllegalStateException("A module creates things only while it acts: " + resource);
        }
        if (created.add(resource)) {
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
        files.write(new Checkpoint(files.run(), journey.id(), journey.file().toAbsolutePath().toString(),
                variant.values(), status, resumed, List.copyOf(created), completed, current, stopped));
    }
}
