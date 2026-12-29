package org.fuin.provewalk.core;

import java.nio.file.Path;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What the viewer is told about a journey in one language.
 *
 * @param title Title of the video.
 * @param steps Number of steps of the journey.
 * @param parts What is told, in this order.
 */
public record Explanation(String title, int steps, List<Part> parts) {

    /** Copies the parts. */
    public Explanation {
        parts = List.copyOf(parts);
    }

    /**
     * What is told at once.
     *
     * @param step Position of the step in the journey, counted from 1.
     * @param before Whether it is about the picture as it is before the step begins.
     * @param bubble What the viewer reads.
     * @param speech What the viewer hears.
     * @param typing How many times faster than recorded the step may be typed.
     * @param switched Whether it begins only when the step shows another screen than the one before.
     * @param picture The file of a picture that the viewer sees meanwhile, or null for what was recorded.
     */
    public record Part(int step, boolean before, String bubble, String speech, double typing,
            boolean switched, @Nullable Path picture) {
    }
}
