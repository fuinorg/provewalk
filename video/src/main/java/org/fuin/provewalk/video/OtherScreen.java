package org.fuin.provewalk.video;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.List;
import org.fuin.provewalk.core.VideoRefusedException;

/** The recording of another screen, read from its beginning to its end. */
final class OtherScreen implements AutoCloseable {

    final BufferedImage picture =
            new BufferedImage(Pictures.WIDTH, Pictures.OTHER_HEIGHT, BufferedImage.TYPE_INT_RGB);

    private final byte[] data = new byte[Pictures.WIDTH * Pictures.OTHER_HEIGHT * Integer.BYTES];

    private final Process decoder;

    private final InputStream pictures;

    private final double begin;

    private long number = -1;

    /** @param clock The time of day at the time zero of the terminal's recording, in seconds since 1970. */
    OtherScreen(Path file, double clock) throws IOException, InterruptedException, VideoRefusedException {
        begin = Media.begin(file) - clock;
        decoder = Media.start(new ProcessBuilder(List.of("ffmpeg", "-v", "error", "-nostdin", "-i", file.toString(),
                "-vf", "fps=" + Encoder.PICTURES_PER_SECOND, "-f", "rawvideo", "-pix_fmt", "bgr0", "-"))
                .redirectError(ProcessBuilder.Redirect.INHERIT));
        pictures = decoder.getInputStream();
    }

    /** Turns to the picture of a time of the terminal's recording. Returns whether it is another one. */
    boolean show(double time) throws IOException, VideoRefusedException {
        final long wanted = Math.max(0, Math.round((time - begin) * Encoder.PICTURES_PER_SECOND));
        final long before = number;
        // The last picture stays if there are no more.
        while (number < wanted && pictures.readNBytes(data, 0, data.length) == data.length) {
            number++;
        }
        if (number < 0) {
            throw new VideoRefusedException("The recording of the other screen has no pictures of "
                    + Pictures.WIDTH + " x " + Pictures.OTHER_HEIGHT);
        }
        if (number == before) {
            return false;
        }
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
                .get(((DataBufferInt) picture.getRaster().getDataBuffer()).getData());
        return true;
    }

    /** The rest of the recording is not for the viewer. */
    @Override
    public void close() {
        decoder.destroyForcibly();
    }
}
