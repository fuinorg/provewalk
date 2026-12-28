package org.fuin.provewalk.surface.intellij;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IdeProfileTest {

    @TempDir
    private Path directory;

    private IdeInstallation installation;

    @BeforeEach
    void install() throws IOException {
        installation = new IdeInstallation(directory.resolve("idea"));
        Files.createDirectories(directory.resolve("idea/bin"));
        Files.writeString(directory.resolve("idea/bin/idea64.vmoptions"), "-Xmx2g\n");
    }

    @Test
    void startsFreshWithThePluginAndTrustsOnlyTheProject() throws Exception {
        final Path profile = directory.resolve("profile");
        Files.createDirectories(profile.resolve("system"));
        Files.writeString(profile.resolve("system/old"), "of an earlier run");

        final IdeProfile created = IdeProfile.create(profile, installation, List.of(zip("plugin/lib/plugin.jar")),
                Map.of("a.split", "0.2"), directory.resolve("a&b"));

        assertThat(profile.resolve("system")).as("nothing of an earlier run").isEmptyDirectory();
        assertThat(profile.resolve("plugins/plugin/lib/plugin.jar")).as("the plugin").hasContent("content");
        assertThat(Files.readString(profile.resolve("config/options/trusted-paths.xml"))).as("trusted directories")
                .containsOnlyOnce("<entry ").contains("key=\"" + directory + "/a&amp;b\"");
        assertThat(Files.readAllLines(created.vmOptions())).as("options of the virtual machine").contains("-Xmx2g",
                "-Dcom.sun.management.jmxremote.host=127.0.0.1", "-Dcom.sun.management.jmxremote.port=" + created.port(),
                "-Dawt.toolkit.name=XToolkit");
    }

    @Test
    void remembersWhatItIsGivenAndIsReadable() throws Exception {
        final Path options = directory.resolve("profile/config/options");

        IdeProfile.create(directory.resolve("profile"), installation, List.of(), Map.of("a.split", "0.2"), directory);

        assertThat(options.resolve("other.xml")).as("the place of a splitter").content()
                .contains("{\"keyToString\": {\"a.split\": \"0.2\"}}");
        assertThat(options.resolve("laf.xml")).as("a light look").content().contains("themeId=\"Islands Light\"");
        assertThat(options.resolve("editor-font.xml")).as("larger code").content().contains("\"FONT_SIZE\" value=\"17\"");
        assertThat(options.resolve("diff.xml")).as("the whole width for a line").content().contains("UnifiedDiffTool");
        assertThat(options.resolve("notifications.xml")).as("no balloons").content().contains("showBalloons=\"false\"");
        assertThatThrownBy(() -> IdeProfile.create(directory.resolve("profile"), installation, List.of(),
                Map.of("a", "]]>"), directory)).as("a value that would end the text").isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesAPluginThatWritesElsewhere() throws Exception {
        final Path plugin = zip("../../outside");

        assertThatThrownBy(() -> IdeProfile.create(directory.resolve("profile"), installation, List.of(plugin),
                Map.of(), directory))
                .as("an entry with a way out").isInstanceOf(IOException.class).hasMessageContaining("../../outside");

        assertThat(directory.resolve("outside")).as("the file outside").doesNotExist();
    }

    private Path zip(String entry) throws IOException {
        final Path file = directory.resolve("plugin.zip");
        try (OutputStream out = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(entry));
            zip.write("content".getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }
}
