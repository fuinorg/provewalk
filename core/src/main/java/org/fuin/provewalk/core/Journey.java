package org.fuin.provewalk.core;

import java.nio.file.Path;
import java.util.List;

/**
 * A completely validated journey.
 *
 * @param id Name of the feature file without its extension.
 * @param file The feature file.
 * @param name Title of the feature.
 * @param variants At least one variant, in the order of the file.
 */
public record Journey(String id, Path file, String name, List<Variant> variants) {

    /** Copies the variants. */
    public Journey {
        variants = List.copyOf(variants);
    }
}
