package org.fuin.provewalk.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** A tiny product with a document store, its modules, and a clock that only moves when somebody waits. */
final class Sample {

    static final String JOURNEY = """
            Feature: Approve a document

              Scenario Outline: A submitted document is approved
                Given author creates document "report"
                When approver approves "report" on <surface>
                Then the archive job finishes for "report"

                Examples:
                  | surface |
                  | web     |
                  | desktop |
            """;

    /** The product: status by document. */
    final Map<String, String> store = new TreeMap<>();

    /** What the modules did, in order. */
    final List<String> actions = new ArrayList<>();

    final FakeTicker ticker = new FakeTicker();

    /** How long the archive job takes, or {@code null} if it never finishes. */
    Duration archiveAfter = Duration.ofSeconds(2);

    boolean approvalIsLost;

    String terminal = "";

    boolean unreadable;

    interface Documents {
        String status(String document);
    }

    interface ApprovalSurface {
        void approve(String document);
    }

    @Step("{identity} creates document {document}")
    static final class CreateDocument implements Module {

        private final Sample sample;

        CreateDocument(Sample sample) {
            this.sample = sample;
        }

        @Override
        public Entry entry(Context context) {
            return Entry.require(Condition.equal("status", "none", () -> status(context)));
        }

        @Override
        public void act(Context context) {
            sample.actions.add("create");
            sample.store.put(context.value("document"), "WAITING");
            context.saveResult("document", "D-17");
        }

        @Override
        public Outcome outcome(Context context) {
            return Outcome.temporary(Condition.equal("status", "WAITING", () -> status(context)));
        }
    }

    @Step(value = "{identity} approves {document} on {surface}", surface = ApprovalSurface.class)
    static final class ApproveDocument implements Module {

        @Override
        public Entry entry(Context context) {
            return Entry.require("document has an ID", () -> context.result("document").equals("D-17"))
                    .and(Condition.equal("status", "WAITING", () -> status(context)));
        }

        @Override
        public void act(Context context) {
            context.surface(ApprovalSurface.class).approve(context.value("document"));
        }

        @Override
        public Outcome outcome(Context context) {
            return Outcome.lasting(Condition.equal("status", "APPROVED", () -> status(context)));
        }
    }

    @Step("the archive job finishes for {document}")
    static final class ArchiveJobFinishes implements Module {

        private final Sample sample;

        ArchiveJobFinishes(Sample sample) {
            this.sample = sample;
        }

        @Override
        public ModuleKind kind() {
            return ModuleKind.WAIT;
        }

        @Override
        public Entry entry(Context context) {
            return Entry.none();
        }

        @Override
        public void act(Context context) {
            // The job runs on its own.
        }

        @Override
        public Outcome outcome(Context context) {
            final long start = sample.ticker.nanos();
            return Outcome.lasting("document is archived", () -> sample.archiveAfter != null
                            && sample.ticker.since(start).compareTo(sample.archiveAfter) >= 0)
                    .within(Duration.ofMinutes(3));
        }
    }

    private static String status(Context context) {
        return context.reader(Documents.class).status(context.value("document"));
    }

    static final class FakeTicker implements Ticker {

        private long now;

        @Override
        public long nanos() {
            return now;
        }

        @Override
        public void sleep(Duration duration) {
            now += duration.toNanos();
        }
    }

    ModuleCatalog catalog() {
        return ModuleCatalog.of(new CreateDocument(this), new ApproveDocument(), new ArchiveJobFinishes(this));
    }

    Bindings bindings() {
        return Bindings.builder()
                .reader(Documents.class, document -> store.getOrDefault(document, "none"))
                .surface("web", ApprovalSurface.class, timeline -> approval("web", timeline))
                .surface("desktop", ApprovalSurface.class, timeline -> approval("desktop", timeline))
                .build();
    }

    private ApprovalSurface approval(String name, Timeline timeline) {
        return document -> {
            actions.add("approve on " + name);
            timeline.record("click", Map.of("target", Map.of("x", 96, "y", 212)));
            timeline.terminal(() -> "an earlier text");
            timeline.terminal(() -> {
                if (unreadable) {
                    throw new IllegalStateException("the terminal is gone");
                }
                return terminal;
            });
            if (!approvalIsLost) {
                store.put(document, "APPROVED");
            }
        };
    }

    Journey read(Path directory, String text) throws IOException, InvalidJourneyException {
        final Path file = Files.writeString(directory.resolve("approve-document.feature"), text);
        return new JourneyReader(catalog(), bindings()).read(file);
    }

    Runner runner(Path directory, RunListener listener) {
        return new Runner(bindings(), directory.resolve("runs"), listener, ticker);
    }
}
