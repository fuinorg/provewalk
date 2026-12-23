package org.fuin.provewalk.core;

import java.util.Map;
import java.util.function.BiConsumer;

/** What a module sees of the run it takes part in. */
public final class Context {

    private final Call call;

    private final Map<String, String> earlierResults;

    private final Bindings bindings;

    private final Bindings.OpenSurfaces surfaces;

    private final Timeline timeline;

    private final BiConsumer<String, String> resultSaver;

    Context(Call call, Map<String, String> earlierResults, Bindings bindings, Bindings.OpenSurfaces surfaces,
            Timeline timeline, BiConsumer<String, String> resultSaver) {
        this.call = call;
        this.earlierResults = Map.copyOf(earlierResults);
        this.bindings = bindings;
        this.surfaces = surfaces;
        this.timeline = timeline;
        this.resultSaver = resultSaver;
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
        final String result = earlierResults.get(name);
        if (result == null) {
            throw new IllegalStateException("No earlier module saved the result \"" + name + "\"");
        }
        return result;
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

    /** Returns the timeline of the run. */
    public Timeline timeline() {
        return timeline;
    }
}
