package org.fuin.provewalk.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Makes narrated videos from a recorded run. The implementation is registered as a {@link java.util.ServiceLoader} service,
 * so that the {@code provewalk} command finds it on the class path.
 */
public interface VideoMaker {

    /**
     * Makes one video per language in which the journey is explained.
     *
     * @param journey The journey that was recorded.
     * @param run The run, with its recording.
     * @param progress Is told in words what has been done.
     * @return The videos.
     * @throws VideoRefusedException Something that the video needs is missing or does not fit.
     */
    List<Path> make(Journey journey, RunFiles run, Consumer<String> progress)
            throws IOException, InterruptedException, VideoRefusedException;
}
