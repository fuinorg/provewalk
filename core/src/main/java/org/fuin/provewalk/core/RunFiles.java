package org.fuin.provewalk.core;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** The directory of one run with its checkpoint and timeline. */
public final class RunFiles {

    static final ObjectMapper JSON =
            JsonMapper.builder().defaultPropertyInclusion(JsonInclude.Value.construct(
                    JsonInclude.Include.NON_NULL, JsonInclude.Include.ALWAYS)).build();

    private static final ObjectWriter PRETTY = JSON.writer(new DefaultPrettyPrinter()
            .withObjectIndenter(new DefaultIndenter("  ", "\n")));

    private final Path directory;

    /** Opens the directory of an existing run. */
    public RunFiles(Path directory) {
        this.directory = directory;
    }

    /** Creates a new directory. If the name is taken, a number is added. */
    static RunFiles create(Path parent, String name) throws IOException {
        Files.createDirectories(parent);
        for (int number = 1;; number++) {
            try {
                return new RunFiles(Files.createDirectory(parent.resolve(number == 1 ? name : name + "-" + number)));
            } catch (FileAlreadyExistsException ex) {
                // Taken by another run: try the next number.
            }
        }
    }

    /** Name of the run. */
    public String run() {
        return String.valueOf(directory.getFileName());
    }

    /** Directory of the run. */
    public Path directory() {
        return directory;
    }

    /** File with one JSON object per timeline event. */
    public Path timeline() {
        return directory.resolve("timeline.jsonl");
    }

    /** File with the progress of the run. */
    public Path checkpoint() {
        return directory.resolve("checkpoint.json");
    }

    /** Reads the saved progress. */
    public Checkpoint readCheckpoint() throws IOException {
        return JSON.readValue(checkpoint().toFile(), Checkpoint.class);
    }

    /** Replaces the checkpoint as a whole, so that a crash never leaves half a file. */
    void write(Checkpoint checkpoint) {
        try {
            final Path next = directory.resolve("checkpoint.json.tmp");
            Files.write(next, PRETTY.writeValueAsBytes(checkpoint));
            Files.move(next, checkpoint(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot write the checkpoint of " + run(), ex);
        }
    }
}
