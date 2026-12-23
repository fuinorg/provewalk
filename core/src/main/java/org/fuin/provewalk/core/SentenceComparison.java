package org.fuin.provewalk.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Compares the sentences of a journey with those that a file repeats, and says for each difference what to do. */
final class SentenceComparison {

    /** A sentence and its position, counted from 1. */
    private record Sentence(int number, String text) {
    }

    private SentenceComparison() {
    }

    static List<String> differences(List<String> journey, List<String> file) {
        final List<String> differences = new ArrayList<>();
        final List<Sentence> missing = new ArrayList<>();
        final List<Sentence> unknown = new ArrayList<>();
        final int[][] common = common(journey, file);
        int i = 0;
        int k = 0;
        while (i < journey.size() || k < file.size()) {
            if (i < journey.size() && k < file.size() && journey.get(i).equals(file.get(k))) {
                i++;
                k++;
            } else if (k == file.size() || i < journey.size() && common[i + 1][k] >= common[i][k + 1]) {
                missing.add(new Sentence(i + 1, journey.get(i)));
                i++;
            } else {
                unknown.add(new Sentence(k + 1, file.get(k)));
                k++;
            }
        }
        for (final Sentence sentence : unknown) {
            final Optional<Sentence> meant = mostSimilar(sentence, missing);
            meant.ifPresent(missing::remove);
            differences.add("step " + sentence.number() + meant.map(now -> now.text().equals(sentence.text())
                    ? " is in the wrong place: \"" + now.text() + "\" is sentence " + now.number() + " of the journey"
                    : " no longer matches the journey:"
                            + "\n  journey: " + now.text()
                            + "\n  file:    " + sentence.text()
                            + "\n  Check whether the explanation is still right, and then take over the sentence.")
                    .orElse(" is not in the journey: \"" + sentence.text() + "\""));
        }
        missing.forEach(sentence -> differences.add("sentence " + sentence.number()
                + " of the journey is not explained: \"" + sentence.text()
                + "\"; explain it or add it with \"hidden: true\""));
        return differences;
    }

    /** Length of the longest common sequence of the sentences from each pair of positions on. */
    private static int[][] common(List<String> journey, List<String> file) {
        final int[][] common = new int[journey.size() + 1][file.size() + 1];
        for (int i = journey.size() - 1; i >= 0; i--) {
            for (int k = file.size() - 1; k >= 0; k--) {
                common[i][k] = journey.get(i).equals(file.get(k))
                        ? common[i + 1][k + 1] + 1
                        : Math.max(common[i + 1][k], common[i][k + 1]);
            }
        }
        return common;
    }

    /** The sentence that shares the most words, if it shares at least half of them. */
    private static Optional<Sentence> mostSimilar(Sentence sentence, List<Sentence> candidates) {
        double most = 0.5;
        Optional<Sentence> found = Optional.empty();
        for (final Sentence candidate : candidates) {
            final double similarity = similarity(sentence.text(), candidate.text());
            if (similarity > most || found.isEmpty() && similarity == most) {
                most = similarity;
                found = Optional.of(candidate);
            }
        }
        return found;
    }

    private static double similarity(String one, String other) {
        final Set<String> shared = words(one);
        shared.retainAll(words(other));
        return 2.0 * shared.size() / (words(one).size() + words(other).size());
    }

    private static Set<String> words(String sentence) {
        return new HashSet<>(Arrays.asList(sentence.split("\\s+")));
    }
}
