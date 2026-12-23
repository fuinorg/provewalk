package org.fuin.provewalk.surface.cli;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;

/** Shows what one command writes, as long as the viewer looks at the terminal in which it runs. */
final class Screen {

    private final PrintStream viewer;

    private final Thread reader;

    /** Everything written so far, to show it again when the viewer comes back. */
    private final ByteArrayOutputStream all = new ByteArrayOutputStream();

    private boolean visible = true;

    private Screen(PrintStream viewer, InputStream written) {
        this.viewer = viewer;
        this.reader = new Thread(() -> copy(written), "screen");
        reader.setDaemon(true);
    }

    static Screen show(PrintStream viewer, InputStream written) {
        final Screen screen = new Screen(viewer, written);
        screen.reader.start();
        return screen;
    }

    private void copy(InputStream written) {
        final byte[] buffer = new byte[8192];
        try {
            for (int length = written.read(buffer); length >= 0; length = written.read(buffer)) {
                write(buffer, length);
            }
        } catch (IOException ex) {
            // The command was ended.
        }
    }

    private synchronized void write(byte[] bytes, int length) {
        all.write(bytes, 0, length);
        if (visible) {
            viewer.write(bytes, 0, length);
            viewer.flush();
        }
    }

    synchronized void hide() {
        visible = false;
    }

    /** Shows everything from the beginning on, and what follows. */
    synchronized void showAgain() {
        visible = true;
        viewer.writeBytes(all.toByteArray());
        viewer.flush();
    }

    /** Waits until everything that an ended command wrote is shown. */
    void finish() throws InterruptedException {
        // A process that the command left behind may keep the output open.
        reader.join(1000);
    }
}
