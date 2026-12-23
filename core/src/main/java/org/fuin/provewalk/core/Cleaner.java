package org.fuin.provewalk.core;

/** Removes resources of one type that a run created. */
@FunctionalInterface
public interface Cleaner {

    /**
     * Removes a resource. One that is already gone, or was never completed, is not an error: it is registered before it
     * is created.
     */
    void remove(String name) throws Exception;
}
