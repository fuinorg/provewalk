package org.fuin.provewalk.surface.desktop;

import java.io.IOException;
import java.util.List;

/** Says what a running app shows. */
interface ElementSource extends AutoCloseable {

    /**
     * Everything the app shows at this moment, or nothing while it is still starting.
     *
     * @throws AppUnreadableException It could not be read completely.
     */
    List<Element> elements() throws IOException, InterruptedException;

    @Override
    void close();

    /** Opens a source for an app that was just started. */
    @FunctionalInterface
    interface Opener {

        /**
         * @param bus Address of the D-Bus session the app runs in.
         * @param app The app, or the process that starts it.
         */
        ElementSource open(String bus, ProcessHandle app) throws IOException, InterruptedException;
    }
}
