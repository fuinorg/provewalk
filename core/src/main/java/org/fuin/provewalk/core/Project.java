package org.fuin.provewalk.core;

import java.util.Optional;

/**
 * What a project contributes to Provewalk. The implementation is registered as a {@link java.util.ServiceLoader}
 * service, so that the {@code provewalk} command finds it on the class path. It must not act when it is created.
 */
public interface Project {

    /** The modules that journeys of this project can use. */
    ModuleCatalog modules();

    /** The readers and surfaces those modules need. */
    Bindings bindings();

    /**
     * How the journeys are played for a viewer in the terminal of this process, or empty if the project does not support
     * it.
     */
    default Optional<Presentation> presentation() {
        return Optional.empty();
    }
}
