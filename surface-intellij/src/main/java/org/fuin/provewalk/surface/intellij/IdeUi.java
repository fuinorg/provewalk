package org.fuin.provewalk.surface.intellij;

import java.awt.Point;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * What a running IDE can be asked and told. Every call is about this moment; {@link Ide} adds the waiting. A project can
 * put a stand-in here to test its own surface without an IDE.
 */
public interface IdeUi extends AutoCloseable {

    /** Whether a project is open and nothing runs in the background. {@code false} while the IDE is still starting. */
    boolean isReady() throws IdeFailedException, InterruptedException;

    /** The dialogs that wait for a person. */
    List<Dialog> dialogs() throws IdeFailedException, InterruptedException;

    /**
     * The visible controls with a fixed component name. Several can have the same one. The IDE's own controls often have
     * no name; they are found by the simple name of their class, or by what a screen reader calls
     * them, such as the text of a button.
     */
    List<Control> controls(String name) throws IdeFailedException, InterruptedException;

    /** The rows that the only tree with this name shows. */
    List<Row> rows(String tree) throws IdeFailedException, InterruptedException;

    /** Opens every row of the only tree with this name that has others below it. */
    void expand(String tree) throws IdeFailedException, InterruptedException;

    /** Scrolls to a row of the only tree with this name and returns where on the screen it can be clicked. */
    Point show(String tree, Row row) throws IdeFailedException, InterruptedException;

    /** Invokes an action by its identifier, as its shortcut or menu entry would. */
    void invokeAction(String id) throws IdeFailedException, InterruptedException;

    /** Invokes an action that opens a dialog, and does not wait for either. */
    void openDialog(String id) throws IdeFailedException, InterruptedException;

    /** Opens a file in the editor at a line, as the IDE's own command does. The first line is 1. */
    void open(Path file, int line) throws IOException, IdeFailedException, InterruptedException;

    /** Moves the pointer to a place on the screen. */
    void pointAt(Point point) throws IdeFailedException, InterruptedException;

    /** Clicks at a place on the screen. */
    void click(Point point) throws IdeFailedException, InterruptedException;

    /** Types a text at the pace of a person who types fast, into what has the focus. */
    void type(String text) throws IdeFailedException, InterruptedException;

    /** Saves a picture of the screen as a PNG file. */
    void screenshot(Path file) throws IOException, IdeFailedException, InterruptedException;

    /** Ends the IDE and waits until it is gone. */
    @Override
    void close() throws IOException, InterruptedException;
}
