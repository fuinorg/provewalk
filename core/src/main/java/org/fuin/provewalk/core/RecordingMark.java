package org.fuin.provewalk.core;

/**
 * Marks in what a presentation writes to its terminal. A terminal does not show them. A recording of the terminal
 * contains them, so that each explanation is spoken at its step and waiting is shortened.
 */
public final class RecordingMark {

    /** The viewer waits for a command from now on. */
    public static final String WAITING = mark("waiting");

    /** Something is typed or there is something to read from now on. */
    public static final String WATCHING = mark("watching");

    /** The journey has ended. What follows is not for the viewer. */
    public static final String END = mark("end");

    private RecordingMark() {
    }

    /**
     * A step begins.
     *
     * @param number Its position in the journey, counted from 1.
     */
    public static String step(int number) {
        return mark("step " + number);
    }

    /** An operating system command with a number that no terminal knows, which terminals ignore. */
    private static String mark(String content) {
        return "\u001b]7391;provewalk " + content + "\u0007";
    }
}
