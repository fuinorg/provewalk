package org.fuin.provewalk.core;

import java.time.Instant;

/**
 * Marks in what a presentation writes to its terminal. A terminal does not show them. A recording of the terminal
 * contains them, so that each explanation is spoken at its step and waiting is shortened.
 */
public final class RecordingMark {

    /** The viewer waits for a command from now on. */
    public static final String WAITING = mark("waiting");

    /** Something is typed or there is something to read from now on. */
    public static final String WATCHING = mark("watching");

    /** From now on, the viewer sees another screen that is recorded by itself, no longer the terminal. */
    public static final String SCREEN = mark("screen");

    /** From now on, the viewer sees the terminal, also if they saw another screen before. */
    public static final String TERMINAL = mark("terminal");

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

    /**
     * Connects the time of the recording with the clock, so that the recording of another screen fits to it.
     *
     * @param now The time at which the mark is written.
     */
    public static String clock(Instant now) {
        return mark("clock " + now.toEpochMilli());
    }

    /** A person clicks at a point of the other screen. */
    public static String click(int x, int y) {
        return mark("click " + x + " " + y);
    }

    /**
     * From now on, the viewer sees one of several other screens, each with a recording of its own.
     *
     * @param name Lower case letters, digits and hyphens.
     */
    public static String screen(String name) {
        if (!name.matches("[a-z0-9-]{1,30}")) {
            throw new IllegalArgumentException("A screen cannot have the name \"" + name + "\"");
        }
        return mark("screen " + name);
    }

    /** An operating system command with a number that no terminal knows, which terminals ignore. */
    private static String mark(String content) {
        return "\u001b]7391;provewalk " + content + "\u0007";
    }
}
