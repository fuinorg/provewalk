package org.fuin.provewalk.cli;

import java.io.PrintStream;
import java.time.Duration;
import java.time.Instant;
import org.fuin.provewalk.core.Call;
import org.fuin.provewalk.core.Journey;
import org.fuin.provewalk.core.RecordingMark;
import org.fuin.provewalk.core.RunListener;
import org.fuin.provewalk.core.RunResult;
import org.fuin.provewalk.core.Variant;

/** Leaves the screen to the scenes until the run has ended, and marks the steps for a recording. */
final class Presenter implements RunListener {

    private final RunListener scenes;

    private final PrintStream out;

    private final Printer printer;

    private int step;

    Presenter(RunListener scenes, PrintStream out) {
        this.scenes = scenes;
        this.out = out;
        this.printer = new Printer(out);
    }

    @Override
    public void runStarted(String run, Journey journey, Variant variant) {
        step = 0;
        mark(RecordingMark.clock(Instant.now()));
        scenes.runStarted(run, journey, variant);
    }

    @Override
    public void moduleStarted(Call call) {
        step++;
        mark(RecordingMark.step(step));
        scenes.moduleStarted(call);
    }

    @Override
    public void modulePassed(Call call, Duration duration) {
        scenes.modulePassed(call, duration);
    }

    @Override
    public void runEnded(RunResult result) {
        scenes.runEnded(result);
        mark(RecordingMark.END);
        printer.emptyLine();
        printer.runEnded(result);
    }

    private void mark(String mark) {
        out.print(mark);
        out.flush();
    }
}
