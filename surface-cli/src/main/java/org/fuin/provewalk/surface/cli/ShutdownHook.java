package org.fuin.provewalk.surface.cli;

/** Does something if this process ends before it was done in the normal way. */
final class ShutdownHook {

    private final Thread thread;

    private ShutdownHook(Thread thread) {
        this.thread = thread;
    }

    static ShutdownHook register(Runnable action) {
        final Thread thread = new Thread(action);
        Runtime.getRuntime().addShutdownHook(thread);
        return new ShutdownHook(thread);
    }

    void cancel() {
        try {
            Runtime.getRuntime().removeShutdownHook(thread);
        } catch (IllegalStateException ex) {
            // This process is already ending, and the hook runs.
        }
    }
}
