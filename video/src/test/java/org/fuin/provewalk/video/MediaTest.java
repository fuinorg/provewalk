package org.fuin.provewalk.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.fuin.provewalk.core.VideoRefusedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

class MediaTest {

    @TempDir
    private Path directory;

    @Test
    @Timeout(60)
    void leavesNoProgramBehindWhenItIsInterrupted() throws Exception {
        assumeTrue(RecordedRunVideosTest.isInstalled("ffmpeg"), "ffmpeg is not installed");
        // Nobody writes into it, so ffmpeg waits forever.
        final Path recording = directory.resolve("screen.mkv");
        assertThat(new ProcessBuilder("mkfifo", recording.toString()).start().waitFor()).as("exit code of mkfifo").isZero();
        final Thread render = new Thread(() -> {
            try {
                Media.stills(recording);
            } catch (IOException | InterruptedException | VideoRefusedException ex) {
                // The interruption is what is tested.
            }
        });
        render.start();
        List<ProcessHandle> decoders = decoders();
        while (decoders.isEmpty()) {
            Thread.sleep(50);
            decoders = decoders();
        }

        render.interrupt();
        render.join();

        final ProcessHandle decoder = decoders.get(0);
        try {
            assertThat(decoder.onExit()).as("ffmpeg ends").succeedsWithin(10, TimeUnit.SECONDS);
        } finally {
            decoder.destroyForcibly();
        }
    }

    private static List<ProcessHandle> decoders() {
        return ProcessHandle.current().children()
                .filter(child -> child.info().command().filter(command -> command.endsWith("ffmpeg")).isPresent()).toList();
    }
}
