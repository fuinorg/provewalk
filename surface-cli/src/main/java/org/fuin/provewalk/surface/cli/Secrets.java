package org.fuin.provewalk.surface.cli;

import java.util.Comparator;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListSet;

/** What was typed secretly. A program that asks for a secret does not show it, but one with a fault may. */
final class Secrets {

    /** The longest first, because one can be the beginning of another. */
    private final Set<String> typed = new ConcurrentSkipListSet<>(
            Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));

    void add(String secret) {
        if (!secret.isEmpty()) {
            typed.add(secret);
        }
    }

    /** Replaces every secret that stands in the text as it was typed. */
    String hide(String text) {
        String shown = text;
        for (final String secret : typed) {
            shown = shown.replace(secret, "(secret)");
        }
        return shown;
    }
}
