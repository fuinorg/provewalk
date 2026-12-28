package org.fuin.provewalk.surface.desktop;

import java.time.Duration;
import java.util.List;
import org.fuin.provewalk.display.VirtualDisplay;

/**
 * Programs that must be installed besides the app.
 *
 * @param display The screen.
 * @param bus Connects the programs of a session. The app must not reach the person's own session.
 * @param keyring Keeps secrets for apps. Without one, an app can stand still until its question for it times out.
 * @param busControl Asks whether the keyring is there.
 * @param hand Moves the pointer and types.
 * @param clipboard Holds text that is pasted. Only an app into which something is pasted needs it.
 * @param limit How long one of them may take for what it is asked to do.
 */
record Programs(VirtualDisplay display, String bus, String keyring, String busControl, String hand,
        String clipboard, Duration limit) {

    static final Programs INSTALLED = new Programs(VirtualDisplay.INSTALLED, "dbus-daemon", "gnome-keyring-daemon", "gdbus",
            "xdotool", "xclip", Duration.ofSeconds(20));

    List<String> names() {
        return List.of(display.server(), display.windowManager(), display.recorder(), bus, keyring, busControl, hand);
    }
}
