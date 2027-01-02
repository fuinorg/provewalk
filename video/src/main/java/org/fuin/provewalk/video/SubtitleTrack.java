package org.fuin.provewalk.video;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.fuin.provewalk.core.VideoRefusedException;

/**
 * Leaves subtitles off until the viewer turns them on. {@code ffmpeg} always enables the first subtitle track of an MP4
 * file, whatever its disposition says, so its track header is changed afterwards.
 */
final class SubtitleTrack {

    private static final int ENABLED = 1;

    private SubtitleTrack() {
    }

    /**
     * Turns the only subtitle track off. Nothing else in the file changes.
     *
     * @throws VideoRefusedException The file has no subtitle track, several, or is no complete MP4 file.
     */
    static void turnOff(Path video) throws IOException, VideoRefusedException {
        try (RandomAccessFile file = new RandomAccessFile(video.toFile(), "rw")) {
            final List<Box> headers = new ArrayList<>();
            for (final Box movie : boxes(file, new Box("", 0, file.length()), "moov")) {
                for (final Box track : boxes(file, movie, "trak")) {
                    if (isSubtitle(file, track)) {
                        headers.addAll(boxes(file, track, "tkhd"));
                    }
                }
            }
            if (headers.size() != 1) {
                throw new VideoRefusedException(video + " has " + headers.size() + " subtitle tracks instead of one");
            }
            // One byte of version, then three of flags.
            final long flags = headers.get(0).start() + 3;
            file.seek(flags);
            final int value = file.readUnsignedByte();
            file.seek(flags);
            file.writeByte(value & ~ENABLED);
        }
    }

    private static boolean isSubtitle(RandomAccessFile file, Box track) throws IOException, VideoRefusedException {
        for (final Box media : boxes(file, track, "mdia")) {
            for (final Box handler : boxes(file, media, "hdlr")) {
                // Version, flags, and a reserved field stand before the kind.
                if ("sbtl".equals(name(file, handler.start() + 8))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<Box> boxes(RandomAccessFile file, Box parent, String name) throws IOException, VideoRefusedException {
        final List<Box> found = new ArrayList<>();
        long at = parent.start();
        while (at + 8 <= parent.end()) {
            file.seek(at);
            long size = Integer.toUnsignedLong(file.readInt());
            int header = 8;
            if (size == 1) {
                file.seek(at + 8);
                size = file.readLong();
                header = 16;
            } else if (size == 0) {
                size = parent.end() - at;
            }
            if (size < header || size > parent.end() - at) {
                throw new VideoRefusedException("The video has a broken part at byte " + at);
            }
            if (name.equals(name(file, at + 4))) {
                found.add(new Box(name, at + header, at + size));
            }
            at += size;
        }
        return found;
    }

    private static String name(RandomAccessFile file, long at) throws IOException {
        final byte[] name = new byte[4];
        file.seek(at);
        file.readFully(name);
        return new String(name, StandardCharsets.ISO_8859_1);
    }

    /** What a box holds, without its header. */
    private record Box(String name, long start, long end) {
    }
}
