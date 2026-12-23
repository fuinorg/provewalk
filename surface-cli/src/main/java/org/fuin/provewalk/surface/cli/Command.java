package org.fuin.provewalk.surface.cli;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A command to run. The words are passed on as they are, without a shell.
 *
 * <p>Words appear in timelines and reports. A secret is therefore never one of them; it is passed as input.
 *
 * @param words Program and arguments.
 * @param directory Where the command runs, or empty for the directory of this process.
 * @param input What the command reads from standard input, or empty for nothing.
 * @param limit Time after which the command is ended.
 */
public record Command(List<String> words, Optional<Path> directory, Optional<String> input, Duration limit) {

    /** Enough for commands that only read or make small changes. */
    private static final Duration DEFAULT_LIMIT = Duration.ofSeconds(30);

    private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9_@%+=:,./-]+");

    private static final Pattern SPECIAL_IN_DOUBLE_QUOTES = Pattern.compile("[\"$`\\\\!]");

    /** Copies the words. */
    public Command {
        words = List.copyOf(words);
        if (words.isEmpty()) {
            throw new IllegalArgumentException("A command needs a program");
        }
    }

    /** Creates a command with a limit of 30 seconds and no input. */
    public static Command of(String... words) {
        return new Command(List.of(words), Optional.empty(), Optional.empty(), DEFAULT_LIMIT);
    }

    /** Runs in this directory. */
    public Command in(Path newDirectory) {
        return new Command(words, Optional.of(newDirectory), input, limit);
    }

    /** Gives the command this text to read. */
    public Command reading(String newInput) {
        return new Command(words, directory, Optional.of(newInput), limit);
    }

    /** Ends the command after this time. */
    public Command within(Duration newLimit) {
        return new Command(words, directory, input, newLimit);
    }

    /** The words as a person would type them, with quotes where a shell needs them. */
    @Override
    public String toString() {
        return words.stream().map(Command::quoted).collect(Collectors.joining(" "));
    }

    private static String quoted(String word) {
        if (PLAIN.matcher(word).matches()) {
            return word;
        }
        // Single quotes keep everything as it is; only they themselves need care.
        return word.contains("'") && !SPECIAL_IN_DOUBLE_QUOTES.matcher(word).find()
                ? "\"" + word + "\""
                : "'" + word.replace("'", "'\\''") + "'";
    }
}
