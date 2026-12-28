package org.fuin.provewalk.surface.desktop;

import java.awt.Point;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * What a running app can be asked and told. Every call is about this moment; {@link App} adds the waiting. A project can
 * put a stand-in here to test its own surface without the app.
 */
public interface AppUi extends AutoCloseable {

    /**
     * Everything the app shows, or nothing while it is still starting.
     *
     * @throws AppUnreadableException It could not be read completely, and another look can succeed.
     */
    List<Element> elements() throws IOException, AppFailedException, InterruptedException;

    /** Moves the pointer to a place on the screen. */
    void pointAt(Point point) throws IOException, AppFailedException, InterruptedException;

    /** Clicks where the pointer is. */
    void click() throws IOException, AppFailedException, InterruptedException;

    /** Types text where the cursor is. */
    void type(String text) throws IOException, AppFailedException, InterruptedException;

    /** Puts text into the clipboard of the session and pastes it where the cursor is. */
    void paste(String text) throws IOException, AppFailedException, InterruptedException;

    /** Turns the wheel where the pointer is: down for a positive number of steps, and up for a negative one. */
    void turnWheel(int steps) throws IOException, AppFailedException, InterruptedException;

    /** Presses keys together, such as {@code ctrl+a}. */
    void press(String keys) throws IOException, AppFailedException, InterruptedException;

    /** Saves a picture of the screen as a PNG file. */
    void screenshot(Path file) throws IOException, AppFailedException, InterruptedException;

    /** Ends the app and waits until it is gone. */
    @Override
    void close() throws IOException, InterruptedException;
}
