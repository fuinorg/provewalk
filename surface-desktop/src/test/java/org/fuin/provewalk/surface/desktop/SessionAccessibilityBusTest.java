package org.fuin.provewalk.surface.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.freedesktop.dbus.annotations.DBusInterfaceName;
import org.freedesktop.dbus.bin.EmbeddedDBusDaemon;
import org.freedesktop.dbus.connections.impl.DBusConnection;
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder;
import org.freedesktop.dbus.interfaces.DBusInterface;
import org.freedesktop.dbus.types.UInt32;
import org.freedesktop.dbus.types.Variant;
import org.fuin.provewalk.surface.desktop.AccessibilityBus.Question;
import org.fuin.provewalk.surface.desktop.AccessibilityBus.UnansweredException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Talks over a real bus, which runs inside of the test. */
class SessionAccessibilityBusTest {

    private static final String BUS = "org.freedesktop.DBus";

    @TempDir
    private Path directory;

    private String address = "";

    private EmbeddedDBusDaemon daemon;

    private DBusConnection session;

    @BeforeEach
    void startBus() throws Exception {
        address = "unix:path=" + directory.resolve("bus");
        daemon = new EmbeddedDBusDaemon(address + ",listen=true");
        daemon.startInBackgroundAndWait();
        session = DBusConnectionBuilder.forAddress(address).withShared(false).build();
    }

    @AfterEach
    void stopBus() throws Exception {
        session.disconnect();
        daemon.close();
    }

    @Test
    void asksAndAnswersForTheWindow() throws Exception {
        offerAccessibility();
        try (AccessibilityBus bus = SessionAccessibilityBus.open(address)) {
            final List<Object> names = bus.ask(new Question(BUS, "/org/freedesktop/DBus", BUS, "ListNames", "", List.of()))
                    .await();
            final String own = ((List<?>) names.get(0)).stream().map(Object::toString).filter(name -> name.startsWith(":"))
                    .reduce((first, last) -> last).orElseThrow();

            final Frame.Extents extents = session.getRemoteObject(own, bus.framePath(), Frame.class).GetExtents(new UInt32(0));

            assertThat(List.of(extents.x, extents.y, extents.width, extents.height)).as("what a Flutter app is told")
                    .containsExactly(0, 0, 0, 0);
        }
    }

    @Test
    void readsListsStructuresAndVariants() throws Exception {
        offerAccessibility();
        try (AccessibilityBus bus = SessionAccessibilityBus.open(address)) {
            assertThat(own(bus, "GetPlaces")).as("as an app names its children").isEqualTo(
                    List.of(List.of(List.of(1, 2, 3, 4), List.of(5, 6, 7, 8))));
            assertThat(own(bus, "GetName")).as("as an app names a property").isEqualTo(List.of("Start"));
        }
    }

    @Test
    void passesAnInterruptOn() throws Exception {
        offerAccessibility();
        try (AccessibilityBus bus = SessionAccessibilityBus.open(address)) {
            final AccessibilityBus.Answer answer = bus.ask(new Question("org.a11y.Bus", "/org/a11y/bus", "org.a11y.Bus",
                    "Sleep", "", List.of()));
            Thread.currentThread().interrupt();

            assertThatThrownBy(answer::await).as("a cancelled journey must not go on")
                    .isInstanceOf(InterruptedException.class);
        }
    }

    @Test
    void saysThatAQuestionWasRefused() throws Exception {
        offerAccessibility();
        try (AccessibilityBus bus = SessionAccessibilityBus.open(address)) {
            final AccessibilityBus.Answer answer = bus.ask(new Question("org.a11y.Bus", "/org/a11y/bus",
                    "org.a11y.Bus", "Unknown", "", List.of()));

            assertThatThrownBy(answer::await).as("it is not a broken bus")
                    .isInstanceOf(UnansweredException.class).hasMessageContaining("Unknown was refused");
        }
    }

    private static List<Object> own(AccessibilityBus bus, String member) throws Exception {
        return bus.ask(new Question("org.a11y.Bus", "/org/a11y/bus", "org.a11y.Bus", member, "", List.of())).await();
    }

    private void offerAccessibility() throws Exception {
        session.requestBusName("org.a11y.Bus");
        session.exportObject("/org/a11y/bus", new Launcher(address));
    }

    /** Knows where the accessibility bus is. */
    @DBusInterfaceName("org.a11y.Bus")
    public interface Addresses extends DBusInterface {

        /** Its address. */
        String GetAddress();

        /** Structures in a list. */
        List<Frame.Extents> GetPlaces();

        /** A value that names its type. */
        Variant<String> GetName();

        /** Answers later. */
        void Sleep() throws InterruptedException;
    }

    private record Launcher(String address) implements Addresses {

        @Override
        public String GetAddress() {
            return address;
        }

        @Override
        public List<Frame.Extents> GetPlaces() {
            return List.of(new Frame.Extents(1, 2, 3, 4), new Frame.Extents(5, 6, 7, 8));
        }

        @Override
        public Variant<String> GetName() {
            return new Variant<>("Start");
        }

        @Override
        public void Sleep() throws InterruptedException {
            Thread.sleep(500);
        }

        @Override
        public String getObjectPath() {
            return "/org/a11y/bus";
        }
    }
}
