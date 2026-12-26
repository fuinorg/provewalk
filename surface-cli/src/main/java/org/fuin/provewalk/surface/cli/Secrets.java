package org.fuin.provewalk.surface.cli;

import java.util.Comparator;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.regex.Pattern;

/** What was typed secretly. A program that asks for a secret does not show it, but one with a fault may. */
final class Secrets {

    private static final String HIDDEN = "(secret)";

    /** The longest first, because one can be the beginning of another. */
    private final Set<String> typed = new ConcurrentSkipListSet<>(
            Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));

    void add(String secret) {
        if (!secret.isEmpty()) {
            typed.add(secret);
        }
    }

    /** What was drawn last at a terminal, without a secret. */
    String hideInDrawn(String written) {
        final String all = hide(Typescript.readable(written));
        final String last = hide(Typescript.drawnLast(written));
        // A secret that was drawn in pieces is recognized only while they are together.
        return count(all) > count(last) ? all : last;
    }

    private static int count(String text) {
        return text.split(Pattern.quote(HIDDEN), -1).length;
    }

    /** Replaces every secret that stands in the text as it was typed. */
    String hide(String text) {
        String shown = text;
        for (final String secret : typed) {
            shown = shown.replace(secret, HIDDEN);
        }
        return shown;
    }
}
