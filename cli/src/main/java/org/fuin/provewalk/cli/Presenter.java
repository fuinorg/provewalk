package org.fuin.provewalk.cli;

import java.time.Duration;
import org.fuin.provewalk.core.Call;
import org.fuin.provewalk.core.Journey;
import org.fuin.provewalk.core.RunListener;
import org.fuin.provewalk.core.RunResult;
import org.fuin.provewalk.core.Variant;

/** Leaves the screen to the scenes until the run has ended. */
final class Presenter implements RunListener {

    private final RunListener scenes;

    private final Printer printer;

    Presenter(RunListener scenes, Printer printer) {
        this.scenes = scenes;
        this.printer = printer;
    }

    @Override
    public void runStarted(String run, Journey journey, Variant variant) {
        scenes.runStarted(run, journey, variant);
    }

    @Override
    public void moduleStarted(Call call) {
        scenes.moduleStarted(call);
    }

    @Override
    public void modulePassed(Call call, Duration duration) {
        scenes.modulePassed(call, duration);
    }

    @Override
    public void runEnded(RunResult result) {
        scenes.runEnded(result);
        printer.emptyLine();
        printer.runEnded(result);
    }
}
