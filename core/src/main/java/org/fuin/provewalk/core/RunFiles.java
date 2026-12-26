package org.fuin.provewalk.core;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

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

    /** File with the last text of the terminal. Only a run that has stopped has it, if one of its modules used a terminal. */
    public Path terminal() {
        return directory.resolve("terminal.txt");
    }

    /** File with the progress of the run. */
    public Path checkpoint() {
        return directory.resolve("checkpoint.json");
    }

    /**
     * Reserves the run for this process until the lock is closed. A checkpoint alone does not tell a crashed run from one
     * that is still active.
     */
    FileChannel lock() throws IOException, RunRefusedException {
        final FileChannel channel = FileChannel.open(directory.resolve("lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (channel.tryLock() != null) {
                return channel;
            }
        } catch (OverlappingFileLockException ex) {
            // Held by this process: the same answer as for another one.
        } catch (IOException ex) {
            channel.close();
            throw ex;
        }
        channel.close();
        throw new RunRefusedException("Run " + run() + " is still active");
    }

    /** Refuses while a process that the run started is alive: what it does would otherwise be missed. */
    void requireNoProcess() throws IOException, RunRefusedException {
        if (!Files.exists(timeline())) {
            return;
        }
        for (final String line : Files.readAllLines(timeline())) {
            final JsonNode event;
            try {
                event = JSON.readTree(line);
            } catch (JsonProcessingException ex) {
                // A crash can leave half a line. All others are still worth reading.
                continue;
            }
            if (event.path("event").asText().equals("process")) {
                final long pid = event.path("pid").asLong();
                final String started = event.path("started").asText();
                final boolean alive = ProcessHandle.of(pid).filter(ProcessHandle::isAlive)
                        .map(process -> process.info().startInstant().map(Instant::toString).orElse(""))
                        .filter(started::equals).isPresent();
                if (alive) {
                    throw new RunRefusedException("Process " + pid + ", which run " + run() + " started in \""
                            + event.path("module").asText() + "\", is still running. Wait until it has ended");
                }
            }
        }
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
