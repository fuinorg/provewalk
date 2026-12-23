package org.fuin.provewalk.surface.cli;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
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
 * @param answers What a person answers when the command asks, in this order. Such a command gets a terminal of its own.
 */
public record Command(List<String> words, Optional<Path> directory, Optional<String> input, Duration limit,
        List<Answer> answers) {

    /**
     * An answer to a question.
     *
     * @param question Part of the question, without line breaks. It must appear before the answer is typed.
     * @param text What the person types before pressing Enter.
     * @param secret Whether the text must not appear in timelines and reports.
     */
    public record Answer(String question, String text, boolean secret) {

        /** What may be shown of the text. */
        String shown() {
            return secret ? "(secret)" : text;
        }

        /** Never contains a secret. */
        @Override
        public String toString() {
            return "Answer[question=" + question + ", text=" + shown() + "]";
        }
    }

    /** Enough for commands that only read or make small changes. */
    private static final Duration DEFAULT_LIMIT = Duration.ofSeconds(30);

    private static final List<String> SHELL = List.of("bash", "-c");

    private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9_@%+=:,./-]+");

    private static final Pattern SPECIAL_IN_DOUBLE_QUOTES = Pattern.compile("[\"$`\\\\!]");

    /** Copies the words. */
    public Command {
        words = List.copyOf(words);
        answers = List.copyOf(answers);
        if (words.isEmpty()) {
            throw new IllegalArgumentException("A command needs a program");
        }
        if (input.isPresent() && !answers.isEmpty()) {
            throw new IllegalArgumentException("A command either reads its input or asks at its terminal");
        }
    }

    /** Creates a command with a limit of 30 seconds and no input. */
    public static Command of(String... words) {
        return new Command(List.of(words), Optional.empty(), Optional.empty(), DEFAULT_LIMIT, List.of());
    }

    /** Creates a command from a line that needs a shell, such as one with a pipe. It is shown as this line. */
    public static Command shell(String line) {
        return of(SHELL.get(0), SHELL.get(1), line);
    }

    /** Runs in this directory. */
    public Command in(Path newDirectory) {
        return new Command(words, Optional.of(newDirectory), input, limit, answers);
    }

    /** Gives the command this text to read. */
    public Command reading(String newInput) {
        return new Command(words, directory, Optional.of(newInput), limit, answers);
    }

    /** Ends the command after this time. */
    public Command within(Duration newLimit) {
        return new Command(words, directory, input, newLimit, answers);
    }

    /** Runs the command at a terminal and gives this answer once the question appears. */
    public Command answering(String question, String text) {
        return answering(new Answer(question, text, false));
    }

    /** Like {@link #answering(String, String)} with a text that is typed but never recorded, such as a password. */
    public Command answeringSecretly(String question, String text) {
        return answering(new Answer(question, text, true));
    }

    private Command answering(Answer answer) {
        final List<Answer> all = new ArrayList<>(answers);
        all.add(answer);
        return new Command(words, directory, input, limit, all);
    }

    /** The words as a person would type them, with quotes where a shell needs them. */
    @Override
    public String toString() {
        final boolean line = words.size() == SHELL.size() + 1 && words.subList(0, SHELL.size()).equals(SHELL);
        return line ? words.get(SHELL.size()) : quoted();
    }

    /** The words as they are, with quotes where a shell needs them. */
    String quoted() {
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
