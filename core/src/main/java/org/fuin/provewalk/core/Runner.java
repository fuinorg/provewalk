package org.fuin.provewalk.core;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Plays journeys, resumes stopped runs, and removes what runs created. The first module that fails stops a run. */
public final class Runner {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT).withZone(ZoneOffset.UTC);

    private final Bindings bindings;

    private final Path runs;

    private final RunListener listener;

    private final Ticker ticker;

    /**
     * Creates a runner.
     *
     * @param bindings The readers and surfaces with which the journeys were validated.
     * @param runs Directory that receives one subdirectory per run.
     * @param listener Follows the progress.
     */
    public Runner(Bindings bindings, Path runs, RunListener listener) {
        this(bindings, runs, listener, Ticker.SYSTEM);
    }

    Runner(Bindings bindings, Path runs, RunListener listener, Ticker ticker) {
        this.bindings = bindings;
        this.runs = runs;
        this.listener = listener;
        this.ticker = ticker;
    }

    /**
     * Runs all variants one after another. After a stop, the remaining variants do not run, because they would change
     * the state that is kept for diagnosis.
     */
    public List<RunResult> run(Journey journey) throws IOException {
        final List<RunResult> results = new ArrayList<>();
        for (final Variant variant : journey.variants()) {
            final RunResult result = run(journey, variant);
            results.add(result);
            if (result.status() != RunStatus.PASSED) {
                break;
            }
        }
        return List.copyOf(results);
    }

    /** Runs one variant from the beginning. */
    public RunResult run(Journey journey, Variant variant) throws IOException {
        final RunFiles files = RunFiles.create(runs, name(journey, variant));
        try (FileChannel lock = files.lock(); JsonTimeline timeline = new JsonTimeline(files.timeline(), ticker);
                Bindings.OpenSurfaces surfaces = bindings.open(timeline)) {
            return new VariantRun(files, journey, variant, bindings, surfaces, timeline, listener, ticker).play();
        } catch (RunRefusedException ex) {
            throw new IllegalStateException("A new run is already in use", ex);
        }
    }

    /**
     * Continues a stopped or crashed run where it ended. Completed modules do not act again unless a lasting outcome is
     * gone.
     *
     * @param journey The journey of the run, read again from its file.
     * @throws RunRefusedException The run cannot be resumed. Its checkpoint is unchanged.
     */
    public RunResult resume(Journey journey, RunFiles files)
            throws IOException, InterruptedException, RunRefusedException {
        try (FileChannel lock = files.lock()) {
            files.requireNoProcess();
            final Checkpoint saved = files.readCheckpoint();
            final Variant variant = resumable(journey, saved);
            try (JsonTimeline timeline = new JsonTimeline(files.timeline(), ticker);
                    Bindings.OpenSurfaces surfaces = bindings.open(timeline)) {
                return new VariantRun(files, journey, variant, bindings, surfaces, timeline, listener, ticker)
                        .resume(saved);
            }
        }
    }

    /** The variant of the saved run, provided that the journey is still the same up to where the run ended. */
    private static Variant resumable(Journey journey, Checkpoint saved) throws RunRefusedException {
        if (saved.status() == RunStatus.PASSED || saved.status() == RunStatus.CLEANED) {
            throw new RunRefusedException("Run " + saved.run() + " is " + saved.status() + " and cannot be resumed");
        }
        final Variant variant = journey.variants().stream().filter(v -> v.values().equals(saved.variant())).findFirst()
                .orElseThrow(() -> new RunRefusedException("The journey no longer has the variant " + saved.variant()));
        final List<String> before = new ArrayList<>(saved.completed().stream().map(Checkpoint.Completed::step).toList());
        saved.interrupted().map(Checkpoint.Current::step).ifPresent(before::add);
        final List<String> now = variant.calls().stream().map(Call::step).limit(before.size()).toList();
        if (!now.equals(before)) {
            throw new RunRefusedException("The journey has changed before the point where the run ended: it was "
                    + before + " and is now " + now);
        }
        return variant;
    }

    /**
     * Removes everything a run created, last things first. Stops at the first resource that cannot be removed; that one
     * and the remaining ones stay registered, so that cleaning up can be repeated.
     *
     * @throws RunRefusedException The run, or a process it started, is still active.
     */
    public void clean(RunFiles files) throws Exception {
        try (FileChannel lock = files.lock()) {
            files.requireNoProcess();
            Checkpoint left = files.readCheckpoint();
            while (!left.created().isEmpty()) {
                final int last = left.created().size() - 1;
                final Checkpoint.Resource resource = left.created().get(last);
                bindings.cleaner(resource.type()).remove(resource.name());
                left = left.with(left.status(), left.created().subList(0, last));
                files.write(left);
                listener.removed(resource);
            }
            files.write(left.with(RunStatus.CLEANED, List.of()));
        }
    }

    private static String name(Journey journey, Variant variant) {
        final StringBuilder name = new StringBuilder(STAMP.format(Instant.now())).append('-').append(slug(journey.id()));
        variant.values().values().stream().map(Runner::slug).filter(s -> !s.isEmpty())
                .forEach(s -> name.append('-').append(s));
        // Leaves room for a number within the usual limit of 255 bytes.
        return name.substring(0, Math.min(name.length(), 200));
    }

    private static String slug(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }
}
