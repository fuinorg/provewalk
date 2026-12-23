package org.fuin.provewalk.surface.intellij;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * An IntelliJ-based IDE for Linux that is installed on this machine. It is only read: configuration and plugins of a run
 * lie in an {@link IdeProfile}.
 *
 * @param home The directory with {@code bin}, {@code lib}, and {@code plugins}.
 */
public record IdeInstallation(Path home) {

    /** JetBrains' plugin that makes an IDE answer to its Driver. It is part of the IDE. */
    private static final String REMOTE_CONTROL = "plugins/performanceTesting/lib/performanceTesting.jar";

    private static final String LAUNCHER = "bin/idea";

    private static final String VM_OPTIONS = "bin/idea64.vmoptions";

    /** The first file that is missing for running this IDE under control, or empty if it can be used. */
    public Optional<Path> missing() {
        return Stream.of(LAUNCHER, VM_OPTIONS, REMOTE_CONTROL).map(home::resolve).filter(Files::notExists).findFirst();
    }

    Path launcher() {
        return home.resolve(LAUNCHER);
    }

    List<String> vmOptions() throws IOException {
        return Files.readAllLines(home.resolve(VM_OPTIONS));
    }

    /** The IDE's own classes for its remote control, so that both sides always have the same version. */
    List<Path> remoteControlLibraries() throws IOException {
        final List<Path> libraries = new ArrayList<>(List.of(home.resolve(REMOTE_CONTROL)));
        try (Stream<Path> files = Files.list(home.resolve("lib"))) {
            files.filter(file -> file.toString().endsWith(".jar")).sorted().forEach(libraries::add);
        }
        return libraries;
    }
}
