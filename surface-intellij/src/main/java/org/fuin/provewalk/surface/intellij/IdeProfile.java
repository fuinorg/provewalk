package org.fuin.provewalk.surface.intellij;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Fresh configuration, caches, and plugins for one run of an IDE, separate from those of the person's own IDE. */
final class IdeProfile {

    /** Only this machine reaches the remote control, which has no authentication. */
    static final String HOST = "127.0.0.1";

    /**
     * What makes a picture of the IDE readable in a video: a light look, larger code, a difference that gives a line the
     * whole width, and no balloon in front of anything. Notifications are still listed in the IDE's own window for them.
     */
    private static final Map<String, String> READABLE = Map.of(
            "laf.xml", """
                    <application>
                      <component name="LafManager" autodetect="false">
                        <laf themeId="Islands Light" />
                      </component>
                    </application>
                    """,
            "editor-font.xml", """
                    <application>
                      <component name="DefaultFont">
                        <option name="VERSION" value="1" />
                        <option name="FONT_SIZE" value="17" />
                        <option name="FONT_SIZE_2D" value="17.0" />
                        <option name="LINE_SPACING" value="1.1" />
                      </component>
                    </application>
                    """,
            "diff.xml", """
                    <application>
                      <component name="DiffSettings">
                        <option name="PLACES_MAP">
                          <entry key="Default">
                            <PlaceSettings>
                              <option name="DIFF_TOOLS_ORDER">
                                <list>
                                  <option value="com.intellij.diff.tools.fragmented.UnifiedDiffTool" />
                                  <option value="com.intellij.diff.tools.simple.SimpleDiffTool" />
                                </list>
                              </option>
                            </PlaceSettings>
                          </entry>
                        </option>
                      </component>
                    </application>
                    """,
            "notifications.xml", """
                    <application>
                      <component name="NotificationConfiguration" showBalloons="false" />
                    </application>
                    """);

    private static final Pattern PLAIN = Pattern.compile("[\\w.-]+");

    private final Path directory;

    private final int port;

    private IdeProfile(Path directory, int port) {
        this.directory = directory;
        this.port = port;
    }

    /**
     * Creates the profile.
     *
     * @param directory Is emptied first.
     * @param remembered What the IDE and its plugins remember from earlier use, such as the place of a splitter.
     * @param project The only directory the IDE trusts, so that it does not ask.
     */
    static IdeProfile create(Path directory, IdeInstallation installation, List<Path> plugins,
            Map<String, String> remembered, Path project) throws IOException {
        delete(directory);
        for (final String name : List.of("config/options", "system", "plugins", "log")) {
            Files.createDirectories(directory.resolve(name));
        }
        for (final Path plugin : plugins) {
            unzip(plugin, directory.resolve("plugins"));
        }
        final IdeProfile profile = new IdeProfile(directory, freePort());
        Files.write(profile.properties(), List.of(
                "idea.config.path=" + directory.resolve("config"),
                "idea.system.path=" + directory.resolve("system"),
                "idea.plugins.path=" + directory.resolve("plugins"),
                "idea.log.path=" + directory.resolve("log"),
                "idea.initially.ask.config=never"));
        // Says that the introduction of the new look has been seen.
        Files.write(directory.resolve("config/early-access-registry.txt"),
                List.of("ide.experimental.ui", "true", "switched.from.classic.to.islands", "true"));
        Files.writeString(directory.resolve("config/options/trusted-paths.xml"), """
                <application>
                  <component name="Trusted.Paths">
                    <option name="TRUSTED_PROJECT_PATHS">
                      <map>
                        <entry key="%s" value="true" />
                      </map>
                    </option>
                  </component>
                </application>
                """.formatted(escaped(project.toString())));
        for (final Map.Entry<String, String> file : READABLE.entrySet()) {
            Files.writeString(directory.resolve("config/options").resolve(file.getKey()), file.getValue());
        }
        Files.writeString(directory.resolve("config/options/other.xml"), """
                <application>
                  <component name="PropertyService"><![CDATA[{"keyToString": {%s}}]]></component>
                </application>
                """.formatted(remembered.entrySet().stream().map(entry -> quoted(entry.getKey()) + ": "
                + quoted(entry.getValue())).sorted().collect(Collectors.joining(", "))));
        final List<String> options = new ArrayList<>(installation.vmOptions());
        options.addAll(profile.options());
        Files.write(profile.vmOptions(), options);
        return profile;
    }

    /** Settings of the IDE. */
    Path properties() {
        return directory.resolve("idea.properties");
    }

    /** Settings of the IDE's virtual machine. */
    Path vmOptions() {
        return directory.resolve("idea.vmoptions");
    }

    /** What the IDE writes to its terminal. */
    Path output() {
        return directory.resolve("ide.out");
    }

    /** Port of the remote control. */
    int port() {
        return port;
    }

    private List<String> options() {
        return List.of(
                "-Dcom.sun.management.jmxremote=true",
                "-Dcom.sun.management.jmxremote.host=" + HOST,
                "-Dcom.sun.management.jmxremote.port=" + port,
                "-Dcom.sun.management.jmxremote.rmi.port=" + port,
                "-Djava.rmi.server.hostname=" + HOST,
                "-Dcom.sun.management.jmxremote.authenticate=false",
                "-Dcom.sun.management.jmxremote.ssl=false",
                "-Dcom.sun.management.jmxremote.serial.filter.pattern=java.**;javax.**;com.intellij.driver.model.**;!*",
                // Without it, the IDE finds a Wayland desktop even if its environment names none.
                "-Dawt.toolkit.name=XToolkit",
                "-Djb.consents.confirmation.enabled=false",
                "-Djb.privacy.policy.text=<!--999.999-->",
                "-Dide.show.tips.on.startup.default.value=false");
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
            return socket.getLocalPort();
        }
    }

    private static void unzip(Path zip, Path target) throws IOException {
        try (InputStream in = Files.newInputStream(zip); ZipInputStream entries = new ZipInputStream(in)) {
            for (ZipEntry entry = entries.getNextEntry(); entry != null; entry = entries.getNextEntry()) {
                final Path file = target.resolve(entry.getName()).normalize();
                if (!file.startsWith(target)) {
                    throw new IOException(zip + " has an entry outside of its own directory: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(file);
                } else {
                    Files.createDirectories(file.resolveSibling("."));
                    Files.copy(entries, file);
                }
            }
        }
    }

    /** Deletes a directory with its content. Links are deleted, not followed. */
    private static void delete(Path directory) throws IOException {
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        final List<Path> all;
        try (Stream<Path> files = Files.walk(directory)) {
            all = files.sorted(Comparator.reverseOrder()).toList();
        }
        for (final Path file : all) {
            Files.delete(file);
        }
    }

    private static String quoted(String text) {
        if (!PLAIN.matcher(text).matches()) {
            throw new IllegalArgumentException("Only letters, digits, and the signs . _ - can be remembered: " + text);
        }
        return "\"" + text + "\"";
    }

    private static String escaped(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
    }
}
