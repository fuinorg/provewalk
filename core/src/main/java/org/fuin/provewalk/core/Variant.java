package org.fuin.provewalk.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One set of parameter values of a journey with the resulting calls.
 *
 * @param values Values from the examples table by column; empty if the journey has only one variant.
 * @param calls The modules to run, in order.
 */
public record Variant(Map<String, String> values, List<Call> calls) {

    /** Copies both and keeps their order. */
    public Variant {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        calls = List.copyOf(calls);
    }
}
