package org.fuin.provewalk.surface.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Rectangle;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.fuin.provewalk.surface.desktop.AccessibilityBus.Answer;
import org.fuin.provewalk.surface.desktop.AccessibilityBus.Question;
import org.fuin.provewalk.surface.desktop.AccessibilityBus.UnansweredException;
import org.junit.jupiter.api.Test;

class AccessibilityElementsTest {

    private static final long CHECKED = 1L << 4;

    private static final long SELECTED = 1L << 23;

    private final Desktop desktop = new Desktop();

    private final AccessibilityElements elements = new AccessibilityElements(desktop, ProcessHandle.current());

    @Test
    void readsWhatIsEmbeddedInTheOrderOfTheApp() throws Exception {
        desktop.add("/app", "application", "", 0, "/window");
        desktop.add("/window", "filler", "", 0, "/view");
        desktop.add("/view", "panel", "", 0, "/dialog", "/done");
        desktop.add("/dialog", "panel", "", 0, "/name");
        desktop.add("/name", "text", "Its name", 0);
        desktop.texts.put("/name", "utils4j");
        desktop.add("/done", "check box", "Done", CHECKED | SELECTED);

        assertThat(elements.elements()).as("the window itself is not part of it").containsExactly(
                element("panel", "", "", Set.of()), element("panel", "", "", Set.of()),
                element("text", "Its name", "utils4j", Set.of()),
                element("check box", "Done", "", Set.of("checked", "selected")));
    }

    @Test
    void readsThePageInABrowserAndNotItsBars() throws Exception {
        desktop.add("/app", "application", "Firefox", 0, "/window");
        desktop.add("/window", "frame", "A page - Firefox", 0, "/bar", "/page");
        desktop.add("/bar", "tool bar", "Navigation", 0);
        desktop.add("/page", "document web", "A page", 0, "/link");
        desktop.add("/link", "link", "More", 0);

        assertThat(elements.elements()).as("what the page shows").containsExactly(element("link", "More", "", Set.of()));
        assertThat(desktop.asked).as("Firefox would end").doesNotContain("Embedded /link");
    }

    @Test
    void takesThePartOfTheWindowBeforeItAsksForAPlace() throws Exception {
        desktop.showsView();

        elements.elements();
        elements.elements();

        assertThat(desktop.asked).as("a Flutter app would wait for itself")
                .containsSubsequence("Embedded /view", "GetExtents /view");
        assertThat(desktop.asked).as("once is enough").containsOnlyOnce("Embedded /view");
        assertThat(desktop.asked).as("the window would ask its own process").doesNotContain("GetExtents /window");
    }

    @Test
    void readsAnAppThatEmbedsNothing() throws Exception {
        desktop.showsView();
        desktop.refused.add("Embedded /view");

        assertThat(elements.elements()).as("it knows its place without our frame").hasSize(1);

        desktop.refused.clear();
        elements.elements();
        elements.elements();

        assertThat(desktop.asked.stream().filter("Embedded /view"::equals)).as("tried again until it is accepted").hasSize(2);
    }

    @Test
    void knowsWhichButtonCanBeUsed() throws Exception {
        desktop.add("/app", "filler", "", 0, "/on", "/off");
        desktop.add("/on", "button", "Next", 0);
        desktop.actions.put("/on", "Tap");
        desktop.add("/off", "button", "Start", 0);
        desktop.actions.put("/off", "");

        assertThat(elements.elements()).as("a disabled button offers no click").extracting(Element::usable)
                .containsExactly(true, false);
    }

    @Test
    void saysThatSomethingDisappeared() throws Exception {
        desktop.showsView();
        desktop.refused.add("GetExtents /view");

        assertThatThrownBy(elements::elements).as("neither half a picture nor an empty one is true")
                .isInstanceOf(AppUnreadableException.class).hasMessageContaining("GetExtents /view");
    }

    @Test
    void readsOnlyItsOwnApp() throws Exception {
        desktop.showsView();
        desktop.process = ProcessHandle.current().parent().orElseThrow().pid();

        assertThat(elements.elements()).as("another app on the same bus").isEmpty();
    }

    @Test
    void saysThatTheBusIsGone() {
        desktop.gone = true;

        assertThatThrownBy(elements::elements).as("another look would not help").isInstanceOf(IOException.class)
                .isNotInstanceOf(AppUnreadableException.class);
    }

    private static Element element(String role, String label, String value, Set<String> states) {
        return new Element(role, label, value, new Rectangle(1, 2, 3, 4), states);
    }

    /** One app on a bus, as a Flutter app describes itself. */
    private static final class Desktop implements AccessibilityBus {

        private final Map<String, List<Object>> nodes = new HashMap<>();

        private final Map<String, String> texts = new HashMap<>();

        private final Map<String, String> actions = new HashMap<>();

        private final List<String> asked = new ArrayList<>();

        private final Set<String> refused = new HashSet<>();

        private long process = ProcessHandle.current().pid();

        private boolean gone;

        void add(String path, String role, String label, long states, String... children) {
            nodes.put(path, List.of(role, label, states, List.of(children)));
        }

        void showsView() {
            add("/app", "application", "", 0, "/window");
            add("/window", "filler", "", 0, "/view");
            add("/view", "panel", "", 0);
        }

        @Override
        public Answer ask(Question question) throws IOException {
            if (gone) {
                throw new IOException("gone");
            }
            final String call = question.member() + " " + question.path();
            asked.add(call);
            return () -> {
                if (refused.contains(call)) {
                    throw new UnansweredException(call);
                }
                return List.of(value(question));
            };
        }

        private Object value(Question question) {
            final String path = question.path();
            if (path.equals("/org/a11y/atspi/accessible/root")) {
                return List.of(List.of(":1.0", "/app"), List.of(":1.0", "/org/a11y/atspi/null"));
            }
            return switch (question.member()) {
                case "GetConnectionUnixProcessID" -> process;
                case "GetRoleName" -> nodes.get(path).get(0);
                case "Get" -> nodes.get(path).get(1);
                case "GetState" -> List.of(nodes.get(path).get(2), 0L);
                case "GetChildren" -> ((List<?>) nodes.get(path).get(3)).stream().map(child -> List.of(":1.0", child)).toList();
                case "GetExtents" -> List.of(1, 2, 3, 4);
                case "GetText" -> texts.get(path);
                case "GetName" -> actions.get(path);
                case "GetInterfaces" -> {
                    final List<String> all = new ArrayList<>(List.of("org.a11y.atspi.Accessible"));
                    if (texts.containsKey(path)) {
                        all.add("org.a11y.atspi.Text");
                    }
                    if (actions.containsKey(path)) {
                        all.add("org.a11y.atspi.Action");
                    }
                    yield all;
                }
                default -> "";
            };
        }

        @Override
        public String framePath() {
            return "/frame";
        }

        @Override
        public void close() {
            gone = true;
        }
    }
}
