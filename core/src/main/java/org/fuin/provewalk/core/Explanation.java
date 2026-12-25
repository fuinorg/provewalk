package org.fuin.provewalk.core;

import java.util.List;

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
     */
    public record Part(int step, boolean before, String bubble, String speech, double typing) {
    }
}
