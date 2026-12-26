package org.fuin.provewalk.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** How far a run is: its completed modules, the running one, and what they saved. Every change is in the checkpoint. */
final class RunProgress {

    private final RunFiles files;

    private final Journey journey;

    private final Variant variant;

    private final JsonTimeline timeline;

    private final List<Checkpoint.Completed> completed = new ArrayList<>();

    private final Map<String, String> results = new LinkedHashMap<>();

    /** A set, because a module that acts again registers the same things again. */
    private final Set<Checkpoint.Resource> created = new LinkedHashSet<>();

    private Map<String, String> ownResults = new LinkedHashMap<>();

    private Phase phase = Phase.ENTRY;

    private boolean resumed;

    RunProgress(RunFiles files, Journey journey, Variant variant, JsonTimeline timeline) {
        this.files = files;
        this.journey = journey;
        this.variant = variant;
        this.timeline = timeline;
    }

    /** Takes over a module that an earlier part of the run completed. */
    void keep(Checkpoint.Completed module) {
        completed.add(module);
        results.putAll(module.results());
    }

    /** Takes over what an earlier part of the run created. */
    void resume(List<Checkpoint.Resource> earlier) {
        created.addAll(earlier);
        resumed = true;
        timeline.record("resumed");
        timeline.removeTerminal();
    }

    boolean resumed() {
        return resumed;
    }

    /** Results of the completed modules. */
    Map<String, String> results() {
        return results;
    }

    /**
     * Begins a module.
     *
     * @param saved What it saved before the run was resumed.
     */
    void begin(Call call, Map<String, String> saved) {
        ownResults = new LinkedHashMap<>(saved);
        timeline.enter(call.moduleId());
    }

    /** Forgets what the running module saved, because it acts from the beginning. */
    void startOver() {
        ownResults = new LinkedHashMap<>();
    }

    /** Saves the phase before it begins, so that a crash shows whether the action may have happened. */
    void enter(Call call, Phase next) {
        phase = next;
        saveRunning(call);
        timeline.record(next.name().toLowerCase(Locale.ROOT));
    }

    void saveResult(Call call, String name, String value) {
        if (phase == Phase.ENTRY) {
            throw new IllegalStateException("A module has no results before it acts: \"" + name + "\"");
        }
        if (!value.equals(ownResults.put(name, value))) {
            saveRunning(call);
        }
    }

    void register(Call call, Checkpoint.Resource resource) {
        if (phase != Phase.ACTION) {
            throw new IllegalStateException("A module creates things only while it acts: " + resource);
        }
        if (created.add(resource)) {
            saveRunning(call);
        }
    }

    void completed(Call call) {
        keep(new Checkpoint.Completed(call.moduleId(), call.step(), ownResults));
        save(RunStatus.RUNNING, null, null);
        timeline.record("passed");
    }

    RunResult.Stop stopped(Call call, String reason, @Nullable Throwable cause) {
        save(RunStatus.STOPPED, null,
                new Checkpoint.Stopped(call.moduleId(), call.step(), phase, reason, ownResults));
        timeline.record("stopped", Map.of("phase", phase, "reason", reason));
        timeline.saveTerminal();
        return new RunResult.Stop(call, phase, reason, Optional.ofNullable(cause));
    }

    void passed() {
        save(RunStatus.PASSED, null, null);
    }

    private void saveRunning(Call call) {
        save(RunStatus.RUNNING, new Checkpoint.Current(call.moduleId(), call.step(), phase, ownResults), null);
    }

    private void save(RunStatus status, Checkpoint.@Nullable Current current, Checkpoint.@Nullable Stopped stopped) {
        files.write(new Checkpoint(files.run(), journey.id(), journey.file().toAbsolutePath().toString(),
                variant.values(), status, resumed, List.copyOf(created), completed, current, stopped));
    }
}
