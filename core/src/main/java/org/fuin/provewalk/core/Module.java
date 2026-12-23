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

    /** The state the module needs before it can act. It is read, never assumed. */
    Entry entry(Context context) throws Exception;

    /** The one thing the module does. Modules that only wait do nothing here. */
    void act(Context context) throws Exception;

    /** What must be true after the action. Called once, after {@link #act(Context)} has returned. */
    Outcome outcome(Context context) throws Exception;
}
