package org.fuin.provewalk.core;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Writes one JSON object per line. Surfaces may record from any thread. A resumed run adds to the file, and its times
 * begin at zero again.
 */
final class JsonTimeline implements Timeline, AutoCloseable {

    private static final Set<String> RESERVED = Set.of("at", "module", "event");

    private final BufferedWriter writer;

    private final Ticker ticker;

    private final long start;

    private String module = "";

    JsonTimeline(Path file, Ticker ticker) throws IOException {
        this.writer = Files.newBufferedWriter(file, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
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
    public synchronized void close() throws IOException {
        writer.close();
    }
}
