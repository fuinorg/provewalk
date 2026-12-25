package org.fuin.provewalk.video;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** NullAway checks only marked packages and says nothing about the others. */
class NullMarkedPackagesTest {

    @Test
    void everyPackageWithMainCodeIsNullMarked() throws IOException {
        final Path root = Path.of("..");

        assertThat(packages(root)).as("packages found, since a wrong root would find none and pass")
                .contains("core/src/main/java/org/fuin/provewalk/core");
        assertThat(unmarked(root)).as("packages that NullAway skips").isEmpty();
    }

    @Test
    void findsAnUnmarkedPackage(@TempDir Path root) throws IOException {
        final Path directory = Files.createDirectories(root.resolve("a/src/main/java/org/example"));
        Files.writeString(directory.resolve("A.java"), "package org.example;");

        assertThat(unmarked(root)).as("the package without a package-info.java")
                .containsExactly("a/src/main/java/org/example");
    }

    private static List<String> unmarked(Path root) throws IOException {
        return packages(root).stream().filter(directory -> !marked(root.resolve(directory))).toList();
    }

    private static List<String> packages(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(file -> file.toString().endsWith(".java"))
                    .map(file -> root.relativize(file.getParent()).toString())
                    // People copy the example, and it is built without NullAway.
                    .filter(directory -> !directory.startsWith("example/"))
                    .filter(directory -> directory.contains("src/main/java/")).distinct().sorted().toList();
        }
    }

    private static boolean marked(Path directory) {
        final Path info = directory.resolve("package-info.java");
        try {
            return Files.exists(info) && Files.readString(info).contains("@NullMarked");
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
