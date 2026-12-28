package org.fuin.provewalk.surface.desktop;

import java.awt.Rectangle;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.freedesktop.dbus.types.UInt32;
import org.fuin.provewalk.surface.desktop.AccessibilityBus.Answer;
import org.fuin.provewalk.surface.desktop.AccessibilityBus.Question;
import org.fuin.provewalk.surface.desktop.AccessibilityBus.UnansweredException;
import org.jspecify.annotations.Nullable;

/**
 * Reads what an app tells screen readers. What a Flutter app shows is embedded below a "filler", which is never asked for
 * its place: it would ask its own process and wait for itself. Of a browser it reads the page, not the bars around it.
 */
final class AccessibilityElements implements ElementSource {

    private static final String TYPE = "org.a11y.atspi.";

    private static final String ACCESSIBLE = TYPE + "Accessible";

    private static final String ACTION = TYPE + "Action";

    private static final String TEXT = TYPE + "Text";

    private static final String FILLER = "filler";

    /** The page in a browser. */
    private static final String PAGE = "document web";

    /** Where the bus says that there is no object. */
    private static final String NOTHING = "/org/a11y/atspi/null";

    private static final UInt32 IN_WINDOW = new UInt32(1);

    /** States by their number in the protocol. */
    private static final Map<Integer, String> STATES = Map.of(4, "checked", 7, "editable", 12, "focused", 23, "selected");

    private static final Set<String> CLICKS = Set.of("tap", "click", "press", "activate");

    private final AccessibilityBus bus;

    private final ProcessHandle app;

    /** What already has our frame instead of the window. */
    private final Set<Reference> framed = new HashSet<>();

    AccessibilityElements(AccessibilityBus bus, ProcessHandle app) {
        this.bus = bus;
        this.app = app;
    }

    static ElementSource open(String session, ProcessHandle app) throws IOException, InterruptedException {
        return new AccessibilityElements(SessionAccessibilityBus.open(session), app);
    }

    @Override
    public List<Element> elements() throws IOException, InterruptedException {
        try {
            final List<Node> apps = new ArrayList<>();
            for (final Reference reference : references(bus.ask(new Question("org.a11y.atspi.Registry",
                    "/org/a11y/atspi/accessible/root", ACCESSIBLE, "GetChildren", "", List.of())))) {
                if (belongs(reference)) {
                    apps.add(new Node(reference, false));
                }
            }
            for (List<Node> level = apps; !level.isEmpty();) {
                level = read(level);
            }
            final List<Element> found = new ArrayList<>();
            apps.forEach(node -> node.addTo(found));
            return found;
        } catch (UnansweredException ex) {
            throw new AppUnreadableException("The app cannot be read: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void close() {
        bus.close();
    }

    /** Whether it is the app or was started by it. */
    private boolean belongs(Reference reference) throws IOException, InterruptedException {
        final long process;
        try {
            process = ((Number) bus.ask(new Question("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus",
                    "GetConnectionUnixProcessID", "s", List.of(reference.name()))).await().get(0)).longValue();
        } catch (UnansweredException ex) {
            return false;
        }
        Optional<ProcessHandle> handle = ProcessHandle.of(process);
        while (handle.isPresent() && !handle.get().equals(app)) {
            handle = handle.get().parent();
        }
        return handle.isPresent();
    }

    /** Asks for all of a level together, since each answer takes its way through the bus. Returns the next level. */
    private List<Node> read(List<Node> level) throws IOException, UnansweredException, InterruptedException {
        final List<Asked> asked = new ArrayList<>();
        for (final Node node : level) {
            asked.add(new Asked(node));
        }
        final List<Node> next = new ArrayList<>();
        for (final Asked one : asked) {
            next.addAll(one.receive());
        }
        for (final Asked one : asked) {
            one.receiveDetails();
        }
        return next;
    }

    private Answer ask(Reference reference, String type, String member, String signature, Object... arguments)
            throws IOException {
        return bus.ask(new Question(reference.name(), reference.path(), type, member, signature, List.of(arguments)));
    }

    /** Takes the part of the window before the first question for a place. */
    private void frame(Reference embedded) throws IOException, InterruptedException {
        if (!framed.contains(embedded)) {
            try {
                ask(embedded, TYPE + "Socket", "Embedded", "s", bus.framePath()).await();
                framed.add(embedded);
            } catch (UnansweredException ex) {
                // An app without Flutter embeds nothing here and knows its place.
            }
        }
    }

    private static List<Reference> references(Answer answer) throws IOException, UnansweredException, InterruptedException {
        final List<Reference> references = new ArrayList<>();
        for (final Object value : list(answer.await().get(0))) {
            final List<?> reference = list(value);
            if (!reference.get(1).toString().equals(NOTHING)) {
                references.add(new Reference(reference.get(0).toString(), reference.get(1).toString()));
            }
        }
        return references;
    }

    private static List<?> list(Object value) {
        return (List<?>) value;
    }

    private static Set<String> states(List<?> bits) {
        final Set<String> states = new TreeSet<>();
        STATES.forEach((number, name) -> {
            final int word = number / Integer.SIZE;
            if (word < bits.size() && (((Number) bits.get(word)).longValue() >> number % Integer.SIZE & 1) == 1) {
                states.add(name);
            }
        });
        return states;
    }

    /** Where something is found on the bus. */
    private record Reference(String name, String path) {
    }

    /** Something in the tree of the app. */
    private static final class Node {

        private final Reference reference;

        private final boolean embedded;

        private final List<Node> children = new ArrayList<>();

        private @Nullable Element element;

        Node(Reference reference, boolean embedded) {
            this.reference = reference;
            this.embedded = embedded;
        }

        void addTo(List<Element> found) {
            if (element != null) {
                found.add(element);
            }
            children.forEach(child -> child.addTo(found));
        }
    }

    /** A node with the questions that are on their way. */
    private final class Asked {

        private final Node node;

        private final Answer role;

        private final Answer children;

        private final @Nullable Answer label;

        private final @Nullable Answer bounds;

        private final @Nullable Answer states;

        private final @Nullable Answer interfaces;

        private @Nullable Answer text;

        /** The name of the first action, which is the main one. A disabled button has none, and its name is empty. */
        private @Nullable Answer action;

        private String roleName = "";

        Asked(Node node) throws IOException {
            this.node = node;
            final Reference reference = node.reference;
            role = ask(reference, ACCESSIBLE, "GetRoleName", "");
            children = ask(reference, ACCESSIBLE, "GetChildren", "");
            label = node.embedded ? ask(reference, "org.freedesktop.DBus.Properties", "Get", "ss", ACCESSIBLE, "Name") : null;
            bounds = node.embedded ? ask(reference, TYPE + "Component", "GetExtents", "u", IN_WINDOW) : null;
            states = node.embedded ? ask(reference, ACCESSIBLE, "GetState", "") : null;
            interfaces = node.embedded ? ask(reference, ACCESSIBLE, "GetInterfaces", "") : null;
        }

        List<Node> receive() throws IOException, UnansweredException, InterruptedException {
            roleName = role.await().get(0).toString();
            final boolean embeds = !node.embedded && roleName.equals(FILLER);
            final boolean page = !node.embedded && roleName.equals(PAGE);
            for (final Reference child : references(children)) {
                // Only for Flutter: Firefox ends at once when it is told of a frame.
                if (embeds) {
                    frame(child);
                }
                node.children.add(new Node(child, node.embedded || embeds || page));
            }
            if (interfaces != null) {
                final List<?> known = list(interfaces.await().get(0));
                text = known.contains(TEXT) ? ask(node.reference, TEXT, "GetText", "ii", 0, -1) : null;
                action = known.contains(ACTION) ? ask(node.reference, ACTION, "GetName", "i", 0) : null;
            }
            return node.children;
        }

        void receiveDetails() throws IOException, UnansweredException, InterruptedException {
            if (label == null || bounds == null || states == null) {
                return;
            }
            final List<Integer> box = list(bounds.await().get(0)).stream().map(number -> ((Number) number).intValue()).toList();
            final Set<String> all = states(list(states.await().get(0)));
            if (action != null && CLICKS.contains(action.await().get(0).toString().toLowerCase(Locale.ROOT))) {
                all.add(Element.CLICKABLE);
            }
            node.element = new Element(roleName, label.await().get(0).toString(),
                    text == null ? "" : text.await().get(0).toString(),
                    new Rectangle(box.get(0), box.get(1), box.get(2), box.get(3)), all);
        }
    }
}
