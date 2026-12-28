package org.fuin.provewalk.surface.intellij;

import static org.fuin.provewalk.surface.intellij.RemoteControl.remote;
import static org.fuin.provewalk.surface.intellij.RemoteControl.remotes;
import static org.fuin.provewalk.surface.intellij.RemoteControl.required;

import java.awt.IllegalComponentStateException;
import java.awt.Point;
import java.awt.Rectangle;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.fuin.provewalk.core.Timeline;
import org.fuin.provewalk.display.Processes;
import org.fuin.provewalk.display.Viewer;
import org.fuin.provewalk.display.VirtualDisplay;
import org.fuin.provewalk.surface.intellij.RemoteControl.Dispatcher;
import org.fuin.provewalk.surface.intellij.RemoteControl.Remote;
import org.fuin.provewalk.surface.intellij.RemoteControl.Session;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/** A real IDE on a screen of its own. */
public final class RunningIde implements IdeUi {

    /** The part of JetBrains' plugin that sees and operates the user interface. */
    private static final String CONTROL = "com.jetbrains.performancePlugin/intellij.performanceTesting.remoteDriver";

    private static final String CONTROL_TYPES = "com.jetbrains.performancePlugin.remotedriver.";

    private static final String ROBOT = CONTROL_TYPES + "robot.SmoothRobot";

    /** How long the IDE may take to open all rows of a tree. */
    private static final int EXPAND_MILLIS = 10_000;

    /** Between two typed characters. */
    private static final int KEY_MILLIS = 25;

    private static final String TREE = CONTROL_TYPES + "fixtures.JTreeTextFixture";

    /** By what a control is found. The last is what a screen reader says, such as the text of a button. */
    private static final List<String> NAMES = List.of("name", "class", "accessiblename");

    private static final String COMPONENT = "java.awt.Component";

    /** The only dialog that asks nothing. */
    private static final String SPLASH_SCREEN = "Splash";

    private static final String ACTIONS = "com.intellij.openapi.actionSystem.ActionManager";

    /** Until the remote control answers. It took 3 s on a virtual machine with 4 processors. */
    private static final Duration START_LIMIT = Duration.ofMinutes(2);

    /** An IDE saves its state when it ends. It took 4 s. */
    private static final Duration END_LIMIT = Duration.ofSeconds(30);

    /** The IDE's own command hands the file over to the open IDE. */
    private static final Duration OPEN_LIMIT = Duration.ofSeconds(30);

    private static final long LOOK_AGAIN_MILLIS = 250;

    private final Processes processes;

    private final Process process;

    private final Optional<Process> recorder;

    private final RemoteControl control;

    /** The IDE's own command for the open IDE, without its arguments. */
    private final ProcessBuilder command;

    private final String launcher;

    private RunningIde(Processes processes, Process process, Optional<Process> recorder, RemoteControl control,
            ProcessBuilder command, String launcher) {
        this.processes = processes;
        this.process = process;
        this.recorder = recorder;
        this.control = control;
        this.command = command;
        this.launcher = launcher;
    }

    /** Programs that must be installed besides the IDE. */
    public static List<String> programs() {
        return List.of(VirtualDisplay.INSTALLED.server(), VirtualDisplay.INSTALLED.windowManager());
    }

    /**
     * Starts an IDE with a project and returns as soon as it answers.
     *
     * @param installation The IDE.
     * @param plugins ZIP files of the plugins under test.
     * @param remembered What the IDE and its plugins remember from earlier use, such as the place of a splitter.
     * @param project Directory that the IDE opens and trusts.
     * @param directory Receives configuration, caches, and logs. It is emptied first and stays for diagnosis.
     * @param timeline Records the processes, so that a run is not resumed while one of them is alive.
     * @param viewer Who watches.
     */
    public static RunningIde start(IdeInstallation installation, List<Path> plugins, Map<String, String> remembered,
            Path project, Path directory, Timeline timeline, Viewer viewer) throws IOException, IdeFailedException, InterruptedException {
        return start(installation, plugins, remembered, project, directory, timeline, viewer, VirtualDisplay.INSTALLED);
    }

    static RunningIde start(IdeInstallation installation, List<Path> plugins, Map<String, String> remembered,
            Path project, Path directory, Timeline timeline, Viewer viewer, VirtualDisplay screen)
            throws IOException, IdeFailedException, InterruptedException {
        final IdeProfile profile = IdeProfile.create(directory, installation, plugins, remembered, project);
        final Processes processes = new Processes(timeline);
        try {
            final String display = screen.start(processes, directory);
            final Optional<Process> recorder = viewer.file().isEmpty() ? Optional.empty()
                    : Optional.of(screen.record(display, processes, directory, viewer.file().get()));
            final ProcessBuilder builder = new ProcessBuilder(installation.launcher().toString(), project.toString())
                    .redirectErrorStream(true).redirectOutput(profile.output().toFile());
            VirtualDisplay.useOnly(display, builder);
            builder.environment().put("IDEA_PROPERTIES", profile.properties().toString());
            builder.environment().put("IDEA_VM_OPTIONS", profile.vmOptions().toString());
            final Process process = builder.start();
            processes.add(process);
            // It finds the open IDE by its configuration. The other options have the port of the remote control, which is taken.
            final ProcessBuilder command = new ProcessBuilder().redirectErrorStream(true)
                    .redirectOutput(directory.resolve("command.out").toFile());
            VirtualDisplay.useOnly(display, command);
            command.environment().put("IDEA_PROPERTIES", profile.properties().toString());
            final RunningIde ide = new RunningIde(processes, process, recorder, connect(process, profile, installation), command,
                    installation.launcher().toString());
            try {
                ide.requireOwnScreen();
            } catch (IdeFailedException | InterruptedException | RuntimeException ex) {
                ide.control.close();
                throw ex;
            }
            return ide;
        } catch (IOException | IdeFailedException | InterruptedException | RuntimeException ex) {
            processes.close();
            throw ex;
        }
    }

    private static RemoteControl connect(Process process, IdeProfile profile, IdeInstallation installation)
            throws IOException, IdeFailedException, InterruptedException {
        final List<Path> libraries = installation.remoteControlLibraries();
        final long end = System.nanoTime() + START_LIMIT.toNanos();
        @Nullable IOException last = null;
        while (System.nanoTime() < end) {
            if (process.waitFor(LOOK_AGAIN_MILLIS, TimeUnit.MILLISECONDS)) {
                throw new IdeFailedException("The IDE ended with exit code " + process.exitValue() + ". Its output is in "
                        + profile.output());
            }
            try {
                final RemoteControl control = RemoteControl.connect(IdeProfile.HOST, profile.port(), libraries);
                if (control.takesCalls()) {
                    return control;
                }
                control.close();
            } catch (IOException ex) {
                last = ex;
            }
        }
        throw new IdeFailedException("The IDE did not answer within " + START_LIMIT.toSeconds() + " s. Its output is in "
                + profile.output(), last);
    }

    /** On a Wayland desktop, the IDE would open its window there instead of on the display it was given. */
    private void requireOwnScreen() throws IdeFailedException, InterruptedException {
        try (Session session = control.open()) {
            final String toolkit = String.valueOf(required(
                    remote(session.statically(Dispatcher.DEFAULT, null, "java.awt.Toolkit", "getDefaultToolkit")).reference(),
                    "className"));
            if (!toolkit.equals("sun.awt.X11.XToolkit")) {
                throw new IdeFailedException("The IDE does not use its own display but the toolkit " + toolkit);
            }
        }
    }

    @Override
    public boolean isReady() throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            final Remote manager = remote(session.statically(Dispatcher.DEFAULT, null,
                    "com.intellij.openapi.project.ProjectManager", "getInstance"));
            final List<Remote> projects = remotes(session.on(Dispatcher.DEFAULT, manager, null,
                    "com.intellij.openapi.project.ProjectManager", "getOpenProjects"));
            if (projects.size() != 1) {
                return false;
            }
            final Remote project = projects.get(0);
            if (!isTrue(session.on(Dispatcher.DEFAULT, project, null, "com.intellij.openapi.project.Project",
                    "isInitialized"))) {
                return false;
            }
            final Remote indexing = remote(session.statically(Dispatcher.DEFAULT, null,
                    "com.intellij.openapi.project.DumbService", "getInstance", project));
            return !isTrue(session.on(Dispatcher.DEFAULT, indexing, null, "com.intellij.openapi.project.DumbService", "isDumb"))
                    && isAtRest(session, project);
        }
    }

    /** Whether the status bar exists and shows no work in the background. */
    private static boolean isAtRest(Session session, Remote project) throws IdeFailedException, InterruptedException {
        final Remote windows = remote(session.statically(Dispatcher.EDT, null, "com.intellij.openapi.wm.WindowManager",
                "getInstance"));
        final Object frame = session.on(Dispatcher.EDT, windows, null, "com.intellij.openapi.wm.WindowManager", "getIdeFrame",
                project);
        if (frame == null) {
            return false;
        }
        final Object bar = session.on(Dispatcher.EDT, remote(frame), null, "com.intellij.openapi.wm.IdeFrame",
                "getStatusBar");
        return bar != null && remotes(session.on(Dispatcher.EDT, remote(bar), null,
                "com.intellij.openapi.wm.ex.StatusBarEx", "getBackgroundProcessModels")).isEmpty();
    }

    @Override
    public List<Dialog> dialogs() throws IdeFailedException, InterruptedException {
        requireAlive();
        final String components;
        try (Session session = control.open()) {
            components = String.valueOf(session.service(Dispatcher.DEFAULT, CONTROL, CONTROL_TYPES + "SwingHierarchyService",
                    "getSwingHierarchyAsDOM", null, false));
        }
        return dialogs(components);
    }

    /** Finds the visible dialogs in the tree of all components. */
    static List<Dialog> dialogs(String components) throws IdeFailedException {
        final List<Dialog> dialogs = new ArrayList<>();
        final NodeList all = parse(components).getElementsByTagName("div");
        for (int i = 0; i < all.getLength(); i++) {
            final Element component = (Element) all.item(i);
            if (component.getAttribute("classhierarchy").contains("java.awt.Dialog")
                    && component.getAttribute("visible").equals("true")
                    && !component.getAttribute("class").equals(SPLASH_SCREEN)) {
                dialogs.add(dialog(component));
            }
        }
        return dialogs;
    }

    private static Dialog dialog(Element dialog) {
        final TreeSet<String> controls = new TreeSet<>();
        final List<String> texts = new ArrayList<>();
        final NodeList all = dialog.getElementsByTagName("div");
        for (int i = 0; i < all.getLength(); i++) {
            final Element component = (Element) all.item(i);
            NAMES.stream().map(component::getAttribute).filter(name -> !name.isEmpty()).forEach(controls::add);
            if (!component.getAttribute("visible_text").isBlank()) {
                texts.add(component.getAttribute("visible_text"));
            }
        }
        return new Dialog(dialog.getAttribute("title"), controls, texts);
    }

    private static Element parse(String xml) throws IdeFailedException {
        try {
            final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml))).getDocumentElement();
        } catch (Exception ex) {
            throw new IdeFailedException("The components of the IDE could not be read: " + ex, ex);
        }
    }

    @Override
    public List<Control> controls(String name) throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            final List<Control> controls = new ArrayList<>();
            for (final Remote component : find(session, name)) {
                try {
                    if (isTrue(session.on(Dispatcher.EDT, component, null, COMPONENT, "isShowing"))) {
                        final Rectangle bounds = bounds(session, component);
                        controls.add(new Control(name,
                                isTrue(session.on(Dispatcher.EDT, component, null, COMPONENT, "isEnabled")),
                                texts(session, component, bounds.getLocation()), bounds));
                    }
                } catch (IdeFailedException ex) {
                    if (!hasDisappeared(ex)) {
                        throw ex;
                    }
                }
            }
            return controls;
        }
    }

    /** Whether a control is no longer on the screen since it was found. The IDE wraps that failure in another one. */
    private static boolean hasDisappeared(IdeFailedException failure) {
        for (@Nullable Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof IllegalComponentStateException) {
                return true;
            }
        }
        return false;
    }

    private static List<Control.Text> texts(Session session, Remote component, Point corner)
            throws IdeFailedException, InterruptedException {
        final List<Control.Text> texts = new ArrayList<>();
        final Object all = session.service(Dispatcher.DEFAULT, CONTROL, CONTROL_TYPES + "SwingHierarchyService",
                "findAllText", component);
        if (all != null) {
            for (final Object text : (List<?>) all) {
                final Point at = new Point((Point) required(text, "getPoint"));
                at.translate(corner.x, corner.y);
                texts.add(new Control.Text(String.valueOf(required(text, "getText")), at));
            }
        }
        return texts;
    }

    private static Rectangle bounds(Session session, Remote component) throws IdeFailedException, InterruptedException {
        final Point corner = (Point) answer(session.on(Dispatcher.EDT, component, null, COMPONENT, "getLocationOnScreen"));
        final Rectangle size = (Rectangle) answer(session.on(Dispatcher.EDT, component, null, COMPONENT, "getBounds"));
        return new Rectangle(corner, size.getSize());
    }

    @Override
    public List<Row> rows(String tree) throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            final Object paths = answer(session.on(Dispatcher.DEFAULT, tree(session, only(session, tree)), CONTROL, TREE,
                    "collectExpandedPaths"));
            final List<Row> rows = new ArrayList<>();
            for (final Object path : (List<?>) paths) {
                rows.add(new Row((Integer) required(path, "getRow"),
                        ((List<?>) required(path, "getPath")).stream().map(String::valueOf).toList()));
            }
            return rows;
        }
    }

    @Override
    public void expand(String tree) throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            session.on(Dispatcher.DEFAULT, tree(session, only(session, tree)), CONTROL, TREE, "expandAll", EXPAND_MILLIS);
        }
    }

    @Override
    public Point show(String tree, Row row) throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            final Remote component = only(session, tree);
            final Point point = (Point) answer(session.on(Dispatcher.DEFAULT, tree(session, component), CONTROL, TREE,
                    "scrollToRowAndGetVisibleCenter", row.number()));
            // After the scrolling, which moves the tree itself.
            final Rectangle bounds = bounds(session, component);
            return new Point(bounds.x + point.x, bounds.y + point.y);
        }
    }

    @Override
    public void invokeAction(String id) throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            final Remote result = execute(session, id, true);
            final String callback = "com.intellij.openapi.util.ActionCallback";
            if (isTrue(session.on(Dispatcher.EDT, result, null, callback, "isRejected"))) {
                throw new IdeFailedException("The IDE rejected the action \"" + id + "\": "
                        + session.on(Dispatcher.EDT, result, null, callback, "getError"));
            }
        }
    }

    @Override
    public void openDialog(String id) throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            execute(session, id, false);
        }
    }

    /** An action that opens a dialog only returns when the dialog is closed, so there it must not be done now. */
    @Override
    public void open(Path file, int line) throws IOException, IdeFailedException, InterruptedException {
        requireAlive();
        final Process opening = command.command(launcher, "--line", String.valueOf(line), file.toString()).start();
        processes.add(opening);
        try {
            if (!opening.waitFor(OPEN_LIMIT.toSeconds(), TimeUnit.SECONDS)) {
                throw new IdeFailedException("The IDE did not open " + file + " within " + OPEN_LIMIT.toSeconds() + " s");
            }
        } finally {
            // Also after an interruption, and with what it has started.
            if (opening.isAlive()) {
                Processes.tree(opening.toHandle()).forEach(ProcessHandle::destroyForcibly);
            }
        }
        if (opening.exitValue() != 0) {
            throw new IdeFailedException("The IDE did not open " + file + " but ended with exit code " + opening.exitValue());
        }
    }

    private static Remote execute(Session session, String id, boolean now) throws IdeFailedException, InterruptedException {
        final Remote manager = remote(session.statically(Dispatcher.EDT, null, ACTIONS, "getInstance"));
        final Object action = session.on(Dispatcher.EDT, manager, null, ACTIONS, "getAction", id);
        if (action == null) {
            throw new IdeFailedException("The IDE has no action \"" + id + "\"");
        }
        return remote(session.on(Dispatcher.EDT, manager, null, ACTIONS, "tryToExecute", remote(action), null, null, null, now));
    }

    @Override
    public void pointAt(Point point) throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            session.on(Dispatcher.DEFAULT, robot(session), CONTROL, ROBOT, "moveMouse", point);
        }
    }

    @Override
    public void click(Point point) throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            session.on(Dispatcher.DEFAULT, robot(session), CONTROL, ROBOT, "click", point,
                    control.constant("RemoteMouseButton", "LEFT"));
        }
    }

    @Override
    public void type(String text) throws IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            final Remote robot = robot(session);
            for (final int character : text.codePoints().toArray()) {
                session.on(Dispatcher.DEFAULT, robot, CONTROL, ROBOT, "enterText", Character.toString(character));
                Thread.sleep(KEY_MILLIS);
            }
        }
    }

    @Override
    public void screenshot(Path file) throws IOException, IdeFailedException, InterruptedException {
        requireAlive();
        try (Session session = control.open()) {
            session.statically(Dispatcher.DEFAULT, "com.jetbrains.performancePlugin",
                    "com.jetbrains.performancePlugin.commands.TakeScreenshotCommandKt", "takeScreenshotWithAwtRobot",
                    file.toAbsolutePath().toString(), "png");
        }
        // The IDE only logs that it could not write the file.
        if (Files.notExists(file)) {
            throw new IOException("The IDE did not write " + file);
        }
    }

    @Override
    public void close() throws IOException, InterruptedException {
        final List<ProcessHandle> tree = Processes.tree(process.toHandle());
        try {
            // It ends the file properly only if it is asked to, and while there is still a screen.
            if (recorder.isPresent()) {
                recorder.get().destroy();
                Processes.awaitEnd(List.of(recorder.get().toHandle()), END_LIMIT);
            }
            if (process.isAlive()) {
                control.exit();
            }
            Processes.awaitEnd(tree, END_LIMIT);
        } catch (IdeFailedException ex) {
            throw new IOException("The IDE did not end by itself and was stopped: " + ex.getMessage(), ex);
        } finally {
            tree.forEach(ProcessHandle::destroyForcibly);
            processes.close();
            control.close();
        }
    }

    private void requireAlive() throws IdeFailedException {
        if (!process.isAlive()) {
            throw new IdeFailedException("The IDE is no longer running. It ended with exit code " + process.exitValue());
        }
    }

    private static List<Remote> find(Session session, String name) throws IdeFailedException, InterruptedException {
        final String quote = name.contains("'") ? "\"" : "'";
        if (name.contains(quote)) {
            throw new IllegalArgumentException("Not a component name: " + name);
        }
        final String searcher = CONTROL_TYPES + "xpath.XpathSearcher";
        return remotes(session.on(Dispatcher.DEFAULT, session.create(CONTROL, searcher), CONTROL, searcher, "findComponents",
                "//div[" + NAMES.stream().map(attribute -> "@" + attribute + "=" + quote + name + quote).collect(Collectors.joining(" or "))
                        + "]", null));
    }

    private static Remote only(Session session, String name) throws IdeFailedException, InterruptedException {
        final List<Remote> found = find(session, name);
        if (found.size() != 1) {
            throw new IdeFailedException("Expected one \"" + name + "\" but found " + found.size());
        }
        return found.get(0);
    }

    private static Remote tree(Session session, Remote component) throws IdeFailedException, InterruptedException {
        return session.create(CONTROL, TREE, robot(session), component);
    }

    private static Remote robot(Session session) throws IdeFailedException, InterruptedException {
        return remote(session.service(Dispatcher.DEFAULT, CONTROL, CONTROL_TYPES + "RobotService", "getRobot"));
    }

    private static boolean isTrue(@Nullable Object answer) {
        return Boolean.TRUE.equals(answer);
    }

    private static Object answer(@Nullable Object answer) throws IdeFailedException {
        if (answer == null) {
            throw new IdeFailedException("The IDE gave no answer");
        }
        return answer;
    }
}
