package org.fuin.provewalk.core;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Plays journeys from the beginning in strict mode: the first module that fails stops the run. */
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
        try (JsonTimeline timeline = new JsonTimeline(files.timeline(), ticker)) {
            return new VariantRun(files, journey, variant, bindings, timeline, listener, ticker).play();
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
