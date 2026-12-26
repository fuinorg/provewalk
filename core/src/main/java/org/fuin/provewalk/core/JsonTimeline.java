package org.fuin.provewalk.core;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Writes one JSON object per line. Surfaces may record from any thread. A resumed run adds to the file, and its times
 * begin at zero again.
 */
final class JsonTimeline implements Timeline, AutoCloseable {

    private static final Set<String> RESERVED = Set.of("at", "module", "event");

    /** Enough for the end of what a command wrote, which says why it failed. */
    static final int LONGEST_TERMINAL = 20_000;

    private final BufferedWriter writer;

    private final Ticker ticker;

    private final long start;

    private final Path terminalFile;

    private String module = "";

    private @Nullable Supplier<String> terminal;

    private String terminalModule = "";

    JsonTimeline(RunFiles files, Ticker ticker) throws IOException {
        this.writer = Files.newBufferedWriter(files.timeline(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        this.terminalFile = files.terminal();
        this.ticker = ticker;
        this.start = ticker.nanos();
    }

    synchronized void enter(String moduleId) {
        this.module = moduleId;
    }

    @Override
    public synchronized void record(String event, Map<String, ?> details) {
        final Map<String, Object> line = new LinkedHashMap<>();
        line.put("at", BigDecimal.valueOf(ticker.since(start).toMillis(), 3));
        line.put("module", module);
        line.put("event", event);
        details.forEach((name, value) -> {
            if (RESERVED.contains(name)) {
                throw new IllegalArgumentException("Reserved timeline field: " + name);
            }
            line.put(name, value);
        });
        try {
            writer.write(RunFiles.JSON.writeValueAsString(line));
            writer.write('\n');
            writer.flush();
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot write the timeline", ex);
        }
    }

    @Override
    public synchronized void terminal(Supplier<String> text) {
        terminal = text;
        terminalModule = module;
    }

    /** Forgets the text of an earlier stop. */
    synchronized void removeTerminal() {
        try {
            Files.deleteIfExists(terminalFile);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot remove " + terminalFile, ex);
        }
    }

    /** Saves what the terminal used last shows. If that fails, the timeline says so, and the result of the run stays. */
    synchronized void saveTerminal() {
        if (terminal == null) {
            return;
        }
        try {
            final String text = terminal.get();
            final String end = text.length() <= LONGEST_TERMINAL ? text
                    : "[the beginning is left out]" + text.substring(text.length() - LONGEST_TERMINAL);
            // Unlike Files.writeString, this accepts a character that was cut in two.
            Files.write(terminalFile, ("Module " + terminalModule + "\n\n" + end).getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ex) {
            record("terminal-lost", Map.of("reason", ex.toString()));
        }
    }

    @Override
    public synchronized void close() throws IOException {
        writer.close();
    }
}
