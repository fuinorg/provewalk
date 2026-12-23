package org.fuin.provewalk.core;

/**
 * Building block of a journey with a fixed contract of entry, action, and outcome.
 *
 * <p>Implementations are annotated with {@link Step} and keep no state: one instance serves all calls and variants.
 * The name of the class, converted to lower case with hyphens, identifies the module in checkpoints and timelines.
 */
public interface Module {

    /** Purpose of the module. */
    default ModuleKind kind() {
        return ModuleKind.ACTION;
    }

    /**
     * Whether the action may be carried out again after a stop that left its outcome unfulfilled, as long as the entry
     * holds. By default a resumed run asks for a decision instead.
     */
    default boolean repeatable() {
        return false;
    }

    /** The state the module needs before it can act. It is read, never assumed. */
    Entry entry(Context context) throws Exception;

    /** The one thing the module does. Modules that only wait do nothing here. */
    void act(Context context) throws Exception;

    /**
     * What must be true after the action. Called after {@link #act(Context)} has returned, and again in a resumed run,
     * where the action may not have happened.
     */
    Outcome outcome(Context context) throws Exception;
}
