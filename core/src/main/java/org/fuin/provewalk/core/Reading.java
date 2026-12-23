package org.fuin.provewalk.core;

import org.jspecify.annotations.Nullable;

/** Reads a current value without changing any state. */
@FunctionalInterface
public interface Reading<T extends @Nullable Object> {

    /** Returns the value as it is now. */
    T read() throws Exception;
}
