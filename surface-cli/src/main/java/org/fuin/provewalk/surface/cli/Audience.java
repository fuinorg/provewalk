package org.fuin.provewalk.surface.cli;

import java.io.IOException;
import java.nio.file.Path;

/** Who watches the commands: a viewer at a terminal, or nobody. */
interface Audience {

    /** Takes what is typed. */
    @FunctionalInterface
    interface Keyboard {
        void type(String text) throws IOException;
    }

    /** How the audience follows a command that a person works with. */
    interface View {

        /** Turns to another, empty terminal. */
        void turnAway(String note) throws InterruptedException;

        /** Comes back and sees everything the command has written. */
        void backTo(String note) throws InterruptedException;

        /** Waits until everything that the ended command wrote is shown. */
        void finish() throws InterruptedException;

        /** Gives the terminal back. */
        void close();
    }

    /** Shows how a command is typed, and lets it run in the directory that the audience sees. */
    void type(Command command, ProcessBuilder builder) throws InterruptedException;

    /**
     * Connects a command that nobody works with.
     *
     * @param out File for what it writes, if the audience does not see it.
     * @param err File for its errors, if the audience does not see them.
     */
    void connect(ProcessBuilder builder, Path out, Path err);

    /** Connects a command that a person works with. */
    void connect(ProcessBuilder builder);

    /** Begins to follow a command that a person works with. */
    View follow(Command command, Process process) throws IOException, InterruptedException;

    /** Types an answer without pressing Enter. */
    void answer(String text, Keyboard keyboard) throws IOException, InterruptedException;

    /** Leaves time to read. */
    void read() throws InterruptedException;

    /** A command has ended. */
    void ended() throws InterruptedException;
}
