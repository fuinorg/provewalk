package org.fuin.provewalk.display;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.fuin.provewalk.core.Timeline;

/** Programs that belong together, such as a display and what is shown there. They are ended together, the last one first, also if this process ends. */
public final class Processes implements AutoCloseable {

    private static final long LOOK_AGAIN_MILLIS = 100;

    private final Timeline timeline;

    private final List<ProcessHandle> started = new ArrayList<>();

    private final Thread hook = new Thread(this::endAll);

    /** @param timeline Is told about every program, so that a run is not resumed while one is alive. */
    public Processes(Timeline timeline) {
        this.timeline = timeline;
        Runtime.getRuntime().addShutdownHook(hook);
    }

    /** Takes over a program that was started. */
    public synchronized void add(Process process) {
        started.add(process.toHandle());
        timeline.process(process.toHandle());
    }

    /** Waits until a program and everything it started are gone, and ends what is left after the limit. */
    public static void awaitEnd(List<ProcessHandle> processes, Duration limit) throws InterruptedException {
        final long end = System.nanoTime() + limit.toNanos();
        while (processes.stream().anyMatch(ProcessHandle::isAlive) && System.nanoTime() < end) {
            Thread.sleep(LOOK_AGAIN_MILLIS);
        }
        processes.forEach(ProcessHandle::destroyForcibly);
    }

    /** A program with everything it has started. The list is taken before the program ends and loses its children. */
    public static List<ProcessHandle> tree(ProcessHandle process) {
        final List<ProcessHandle> tree = new ArrayList<>(List.of(process));
        process.descendants().forEach(tree::add);
        return tree;
    }

    private synchronized void endAll() {
        for (int i = started.size() - 1; i >= 0; i--) {
            tree(started.get(i)).forEach(ProcessHandle::destroyForcibly);
        }
        for (final ProcessHandle process : started) {
            try {
                process.onExit().get(10, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ex) {
                // It was ended forcibly, and nothing more can be done here.
            }
        }
        started.clear();
    }

    @Override
    public void close() {
        endAll();
        try {
            Runtime.getRuntime().removeShutdownHook(hook);
        } catch (IllegalStateException ex) {
            // This process is already ending, and the hook runs.
        }
    }
}
