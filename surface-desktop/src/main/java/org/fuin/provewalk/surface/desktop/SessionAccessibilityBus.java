package org.fuin.provewalk.surface.desktop;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.freedesktop.dbus.connections.impl.DBusConnection;
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder;
import org.freedesktop.dbus.exceptions.DBusException;
import org.freedesktop.dbus.messages.Error;
import org.freedesktop.dbus.messages.Message;
import org.freedesktop.dbus.messages.MethodCall;
import org.freedesktop.dbus.types.UInt32;
import org.freedesktop.dbus.types.Variant;
import org.jspecify.annotations.Nullable;

/** The accessibility bus that belongs to a D-Bus session. */
final class SessionAccessibilityBus implements AccessibilityBus {

    private static final String FRAME = "/org/fuin/provewalk/frame";

    private static final Duration LIMIT = Duration.ofSeconds(5);

    /** The session may have to start its accessibility bus first. */
    private static final Duration START_LIMIT = Duration.ofSeconds(20);

    private final DBusConnection connection;

    private SessionAccessibilityBus(DBusConnection connection) {
        this.connection = connection;
    }

    /** Asks the session for its accessibility bus, which starts it if needed, and connects to that. */
    static SessionAccessibilityBus open(String session) throws IOException, InterruptedException {
        final String address;
        try (DBusConnection connection = connect(session)) {
            address = send(connection, new Question("org.a11y.Bus", "/org/a11y/bus", "org.a11y.Bus", "GetAddress", "",
                    List.of()), START_LIMIT).await().get(0).toString();
        } catch (UnansweredException ex) {
            throw new IOException("The session has no accessibility bus: " + ex.getMessage(), ex);
        }
        final DBusConnection connection = connect(address);
        try {
            connection.exportObject(FRAME, new Origin());
        } catch (DBusException ex) {
            connection.disconnect();
            throw new IOException("The accessibility bus does not accept the part of the window: " + ex.getMessage(), ex);
        }
        return new SessionAccessibilityBus(connection);
    }

    @Override
    public Answer ask(Question question) throws IOException {
        return send(connection, question, LIMIT);
    }

    @Override
    public String framePath() {
        return FRAME;
    }

    @Override
    public void close() {
        connection.disconnect();
    }

    private static DBusConnection connect(String address) throws IOException {
        try {
            return DBusConnectionBuilder.forAddress(address).withShared(false).build();
        } catch (DBusException ex) {
            throw new IOException("Cannot connect to the bus " + address + ": " + ex.getMessage(), ex);
        }
    }

    private static Answer send(DBusConnection connection, Question question, Duration limit) throws IOException {
        if (!connection.isConnected()) {
            throw new IOException("The connection to the bus has ended");
        }
        final MethodCall call;
        try {
            call = connection.getMessageFactory().createMethodCall(null, question.name(), question.path(), question.type(),
                    question.member(), (byte) 0, question.signature().isEmpty() ? null : question.signature(),
                    question.arguments().toArray());
        } catch (DBusException ex) {
            throw new IOException("Cannot ask for " + question.member() + ": " + ex.getMessage(), ex);
        }
        connection.sendMessage(call);
        return () -> {
            final @Nullable Message reply = call.getReply(limit.toMillis());
            // The library ends its waiting with the flag set again and no reply.
            if (Thread.interrupted()) {
                throw new InterruptedException("Interrupted while waiting for " + question.member());
            }
            if (reply == null) {
                throw new UnansweredException(question.member() + " was not answered within " + limit.toSeconds() + " s");
            }
            return values(question, reply);
        };
    }

    private static List<Object> values(Question question, Message reply) throws IOException, UnansweredException {
        try {
            final List<Object> values = plain(reply.getParameters());
            if (reply instanceof Error) {
                throw new UnansweredException(question.member() + " was refused: " + reply.getName() + " " + values);
            }
            return values;
        } catch (DBusException ex) {
            throw new IOException("Cannot read the answer to " + question.member() + ": " + ex.getMessage(), ex);
        }
    }

    private static List<Object> plain(Object[] values) {
        return Arrays.stream(values).filter(Objects::nonNull).map(SessionAccessibilityBus::plain).toList();
    }

    private static Object plain(Object value) {
        if (value instanceof Variant<?> variant) {
            return plain(variant.getValue());
        }
        if (value instanceof Object[] values) {
            return plain(values);
        }
        return value instanceof List<?> list ? plain(list.toArray()) : value;
    }

    /** The window begins where the screen begins, since the app fills it. */
    private static final class Origin implements Frame {

        @Override
        public Extents GetExtents(UInt32 relativeTo) {
            return new Extents(0, 0, 0, 0);
        }

        @Override
        public String getObjectPath() {
            return FRAME;
        }
    }
}
