package org.fuin.provewalk.core;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** One run of one variant. */
final class VariantRun {

    private final RunFiles files;

    private final Journey journey;

    private final Variant variant;

    private final Bindings bindings;

    private final Bindings.OpenSurfaces surfaces;

    private final RunListener listener;

    private final Ticker ticker;

    private final RunProgress progress;

    private final Verifier verifier;

    private boolean interrupted;

    VariantRun(RunFiles files, Journey journey, Variant variant, Bindings bindings, Bindings.OpenSurfaces surfaces,
            JsonTimeline timeline, RunListener listener, Ticker ticker) {
        this.files = files;
        this.journey = journey;
        this.variant = variant;
        this.bindings = bindings;
        this.surfaces = surfaces;
        this.listener = listener;
        this.ticker = ticker;
        this.progress = new RunProgress(files, journey, variant, timeline);
        this.verifier = new Verifier(listener, ticker);
    }

    RunResult play() {
        return playFrom(0, Optional.empty());
    }

    RunResult resume(Checkpoint saved) throws InterruptedException, RunRefusedException {
        final int from = recheck(saved.completed());
        progress.resume(saved.created());
        // After a rewind, the module at which the run ended is reached again in the normal way.
        return playFrom(from, from < saved.completed().size() ? Optional.empty()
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
            progress.keep(before.get(i));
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
        return Verifier.lost(outcome);
    }

    /**
     * Plays the modules from a position on.
     *
     * @param acted The first of them, if it may have acted before the run was resumed.
     */
    private RunResult playFrom(int from, Optional<Checkpoint.Current> acted) {
        try {
            listener.runStarted(files.run(), journey, variant);
            final List<RunResult.Passed> passed = new ArrayList<>();
            Optional<RunResult.Stop> stop = Optional.empty();
            for (int i = from; i < variant.calls().size(); i++) {
                final Call call = variant.calls().get(i);
                final long start = ticker.nanos();
                stop = playModule(call, i == from ? acted : Optional.empty());
                if (stop.isPresent()) {
                    break;
                }
                final Duration duration = ticker.since(start);
                passed.add(new RunResult.Passed(call, duration));
                listener.modulePassed(call, duration);
            }
            if (stop.isEmpty()) {
                progress.passed();
            }
            final RunResult result = new RunResult(files, variant, progress.resumed(), passed, stop);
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
        return new Context(call, progress.results(), bindings, surfaces,
                (name, value) -> progress.saveResult(call, name, value),
                resource -> progress.register(call, resource));
    }

    private Optional<RunResult.Stop> playModule(Call call, Optional<Checkpoint.Current> acted) {
        progress.begin(call, acted.map(Checkpoint.Current::results).orElse(Map.of()));
        listener.moduleStarted(call);
        final Context context = context(call);
        try {
            if (acted.isEmpty() || !alreadyDone(call, context)) {
                progress.startOver();
                progress.enter(call, Phase.ENTRY);
                verifier.requireEntry(call.module().entry(context));
                progress.enter(call, Phase.ACTION);
                call.module().act(context);
                progress.enter(call, Phase.OUTCOME);
                verifier.verify(call, call.module().outcome(context));
            }
        } catch (ModuleFailedException ex) {
            return Optional.of(progress.stopped(call, String.valueOf(ex.getMessage()), ex.getCause()));
        } catch (InterruptedException ex) {
            interrupted = true;
            return Optional.of(progress.stopped(call, "The run was interrupted", ex));
        } catch (Exception | AssertionError ex) {
            return Optional.of(progress.stopped(call, ex.toString(), ex));
        }
        progress.completed(call);
        return Optional.empty();
    }

    /**
     * Whether a module that may have acted before the run was resumed has reached its outcome.
     *
     * @return {@code false} if it is safe to act again.
     * @throws ModuleFailedException The outcome is missing, and acting again is not safe.
     */
    private boolean alreadyDone(Call call, Context context) throws Exception {
        if (call.module().kind() == ModuleKind.WAIT) {
            return false;
        }
        // Stays the phase until it is clear that the module may act again: the next resume must ask the same question.
        progress.enter(call, Phase.OUTCOME);
        final String missing;
        final @Nullable Throwable cause;
        try {
            verifier.verify(call, call.module().outcome(context));
            listener.moduleRechecked(call, "had already reached its outcome and does not act again");
            return true;
        } catch (InterruptedException ex) {
            throw ex;
        } catch (ModuleFailedException ex) {
            missing = String.valueOf(ex.getMessage());
            cause = ex.getCause();
        } catch (Exception | AssertionError ex) {
            missing = ex.toString();
            cause = ex;
        }
        if (!call.module().repeatable()) {
            throw new ModuleFailedException("The module may have acted before, but its outcome is missing, and acting again is not"
                    + " known to be safe. Complete the action by hand and resume, or clean up and start over: " + missing, cause);
        }
        try {
            verifier.requireEntry(call.module().entry(context));
        } catch (ModuleFailedException ex) {
            throw new ModuleFailedException("The module cannot act again: " + ex.getMessage() + "; its outcome is missing: "
                    + missing, ex.getCause() == null ? cause : ex.getCause());
        }
        listener.moduleRechecked(call, "acts again: " + missing);
        return false;
    }
}
