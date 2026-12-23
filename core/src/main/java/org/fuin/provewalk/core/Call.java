package org.fuin.provewalk.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A sentence of a journey, bound to its module.
 *
 * @param moduleId Name of the module.
 * @param module The module.
 * @param surface Interface through which the module acts, or {@code Void.class}.
 * @param step The sentence as written, with the values of the variant.
 * @param values Parameter values by name.
 */
public record Call(String moduleId, Module module, Class<?> surface, String step, Map<String, String> values) {

    /** Copies the values and keeps their order. */
    public Call {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }
}
