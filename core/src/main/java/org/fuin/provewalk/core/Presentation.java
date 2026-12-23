package org.fuin.provewalk.core;

/**
 * How a project plays its journeys for a viewer. The modules and the verification are the same as in a test run.
 *
 * @param bindings Readers, cleaners, and surfaces that act visibly.
 * @param scenes Shows what belongs before and after a module, such as a look at its result.
 */
public record Presentation(Bindings bindings, RunListener scenes) {
}
