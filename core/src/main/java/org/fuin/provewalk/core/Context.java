package org.fuin.provewalk.core;

import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** What a module sees of the run it takes part in. */
public final class Context {

    private final Call call;

    private final Map<String, String> earlierResults;

    private final Bindings bindings;

    private final Bindings.OpenSurfaces surfaces;

    private final BiConsumer<String, String> resultSaver;

    private final Consumer<Checkpoint.Resource> register;

    Context(Call call, Map<String, String> earlierResults, Bindings bindings, Bindings.OpenSurfaces surfaces,
            BiConsumer<String, String> resultSaver, Consumer<Checkpoint.Resource> register) {
        this.call = call;
        this.earlierResults = Map.copyOf(earlierResults);
        this.bindings = bindings;
        this.surfaces = surfaces;
        this.resultSaver = resultSaver;
        this.register = register;
    }

    /** Returns the value the journey gives to a parameter of this module. */
    public String value(String parameter) {
        final String value = call.values().get(parameter);
        if (value == null) {
            throw new IllegalArgumentException("Module \"" + call.moduleId() + "\" has no parameter \"" + parameter + "\"");
        }
        return value;
    }

    /** Returns a result saved by an earlier module. */
    public String result(String name) {
        return findResult(name).orElseThrow(
                () -> new IllegalStateException("No earlier module saved the result \"" + name + "\""));
    }

    /**
     * Returns a result saved by an earlier module, or empty if there is none. A module that can also be the first one of a
     * journey then reads the value itself.
     */
    public Optional<String> findResult(String name) {
        return Optional.ofNullable(earlierResults.get(name));
    }

    /**
     * Saves a named value for later modules. It is written to the checkpoint at once and must not be a secret.
     *
     * <p>A name belongs to the module that saves it first. A module that can be called several times in a journey
     * therefore includes a parameter value in the name.
     */
    public void saveResult(String name, String value) {
        if (earlierResults.containsKey(name)) {
            throw new IllegalStateException("An earlier module already saved the result \"" + name + "\"");
        }
        resultSaver.accept(name, value);
    }

    /**
     * Registers something the module is about to create, so that it can be removed after the run. It is written to the
     * checkpoint at once: call this before creating it, and only after the entry has shown that it does not exist.
     */
    public void creates(String type, String name) {
        // An unknown type must fail now and not when somebody cleans up.
        bindings.cleaner(type);
        register.accept(new Checkpoint.Resource(type, name));
    }

    /** Returns the reader for independently verifying state. */
    public <T> T reader(Class<T> type) {
        return bindings.reader(type);
    }

    /** Returns the implementation for the surface the journey selected. */
    public <T> T surface(Class<T> type) {
        if (!type.equals(call.surface())) {
            throw new IllegalArgumentException(
                    "Module \"" + call.moduleId() + "\" does not declare the surface interface " + type.getName());
        }
        return surfaces.surface(type, value(Step.SURFACE_PARAMETER));
    }
}
