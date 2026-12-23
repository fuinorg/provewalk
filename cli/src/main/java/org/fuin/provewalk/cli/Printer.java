package org.fuin.provewalk.cli;

import java.io.PrintStream;
import java.time.Duration;
import java.util.Locale;
import org.fuin.provewalk.core.Call;
import org.fuin.provewalk.core.Checkpoint;
import org.fuin.provewalk.core.Journey;
import org.fuin.provewalk.core.RunListener;
import org.fuin.provewalk.core.RunResult;
import org.fuin.provewalk.core.Variant;

/** Reports the progress of a run, one line per event. */
final class Printer implements RunListener {

    private final PrintStream out;

    Printer(PrintStream out) {
        this.out = out;
    }

    void emptyLine() {
        out.println();
    }

    @Override
    public void runStarted(String run, Journey journey, Variant variant) {
        out.println(journey.name() + (variant.values().isEmpty() ? "" : " " + variant.values()));
    }

    @Override
    public void moduleRechecked(Call call, String decision) {
        out.println("  resumed " + call.step() + ": " + decision);
    }

    @Override
    public void removed(Checkpoint.Resource resource) {
        out.println("  removed " + resource.type() + " " + resource.name());
    }

    @Override
    public void moduleWaiting(Call call, String reason, Duration elapsed) {
        out.println("  waiting " + call.step() + " (" + seconds(elapsed) + "): " + reason);
    }

    @Override
    public void modulePassed(Call call, Duration duration) {
        out.println("  passed  " + call.step() + " (" + seconds(duration) + ")");
    }

    @Override
    public void runEnded(RunResult result) {
        result.stop().ifPresent(stop -> {
            out.println("  STOPPED " + stop.call().step());
            out.println("          during " + stop.phase().name().toLowerCase(Locale.ROOT) + ": "
                    + stop.reason().replace("\n", "\n          "));
            out.println("          Nothing was cleaned up.");
        });
        out.println(result.status() + (result.resumed() ? " after a resume, which is not a clean run" : "")
                + ", saved in " + result.files().directory());
    }

    private static String seconds(Duration duration) {
        return String.format(Locale.ROOT, "%.1f s", duration.toMillis() / 1000.0);
    }
}
