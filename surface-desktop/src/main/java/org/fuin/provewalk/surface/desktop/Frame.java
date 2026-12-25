package org.fuin.provewalk.surface.desktop;

import org.freedesktop.dbus.Struct;
import org.freedesktop.dbus.annotations.DBusInterfaceName;
import org.freedesktop.dbus.annotations.Position;
import org.freedesktop.dbus.interfaces.DBusInterface;
import org.freedesktop.dbus.types.UInt32;

/**
 * Stands for the window around what a Flutter app shows. The app asks its window over D-Bus where it is, whenever somebody
 * asks for the place of an element. Since both are the same process, it would wait for itself until the question times out.
 * So this one takes the window's part and answers. Public only because the D-Bus library calls it.
 */
@DBusInterfaceName("org.a11y.atspi.Component")
public interface Frame extends DBusInterface {

    /** Where the frame begins. Places are therefore relative to the app's own view. */
    @SuppressWarnings("java:S100")
    Extents GetExtents(UInt32 relativeTo);

    /** A place and a size. */
    final class Extents extends Struct {

        /** Left. */
        @Position(0)
        public final int x;

        /** Top. */
        @Position(1)
        public final int y;

        /** Width. */
        @Position(2)
        public final int width;

        /** Height. */
        @Position(3)
        public final int height;

        /** Creates a place with its size. */
        public Extents(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }
}
