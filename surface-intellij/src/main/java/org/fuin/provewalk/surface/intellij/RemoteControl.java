package org.fuin.provewalk.surface.intellij;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.management.JMException;
import javax.management.MBeanServerConnection;
import javax.management.ObjectName;
import javax.management.RuntimeMBeanException;
import javax.management.remote.JMXConnector;
import javax.management.remote.JMXConnectorFactory;
import javax.management.remote.JMXServiceURL;
import org.jspecify.annotations.Nullable;

/**
 * Calls methods inside a running IDE through the interface that JetBrains made for its Driver. The classes that travel
 * between the two come from the installed IDE. That avoids a dependency on a library for exactly one IDE version, and
 * the names below are the only ones that a new IDE could change.
 */
final class RemoteControl implements AutoCloseable {

    /** On which thread of the IDE a call runs. */
    enum Dispatcher {
        /** Any thread. */
        DEFAULT,
        /** The one that changes the user interface. */
        EDT
    }

    /** An object that stays inside the IDE. */
    record Remote(Object reference) {
    }

    private static final String MODEL = "com.intellij.driver.model.";

    private static final String CALL = MODEL + "transport.RemoteCall";

    /** An IDE that is busy answers late, and one that hangs never does. */
    private static final Duration ANSWER_LIMIT = Duration.ofSeconds(60);

    private final URLClassLoader classes;

    private final JMXConnector connector;

    private final MBeanServerConnection server;

    private final ObjectName invoker;

    /** A call cannot be given a time limit, so another thread makes it. */
    private final ExecutorService caller = Executors.newSingleThreadExecutor(task -> {
        final Thread thread = new Thread(task, "provewalk-ide");
        thread.setDaemon(true);
        return thread;
    });

    private RemoteControl(URLClassLoader classes, JMXConnector connector, ObjectName invoker) throws IOException {
        this.classes = classes;
        this.connector = connector;
        this.server = connector.getMBeanServerConnection();
        this.invoker = invoker;
    }

    /**
     * Connects to an IDE.
     *
     * @throws IOException Nobody listens at the port yet.
     */
    static RemoteControl connect(String host, int port, List<Path> libraries) throws IOException {
        // Nothing of this process may take the place of the IDE's classes.
        final URLClassLoader classes = new URLClassLoader(libraries.stream().map(RemoteControl::url).toArray(URL[]::new),
                ClassLoader.getPlatformClassLoader());
        try {
            final JMXConnector connector = JMXConnectorFactory.connect(
                    new JMXServiceURL("service:jmx:rmi:///jndi/rmi://" + host + ":" + port + "/jmxrmi"),
                    Map.of(JMXConnectorFactory.DEFAULT_CLASS_LOADER, classes));
            return new RemoteControl(classes, connector, new ObjectName("com.intellij.driver:type=Invoker"));
        } catch (IOException ex) {
            classes.close();
            throw ex;
        } catch (JMException ex) {
            classes.close();
            throw new IllegalStateException(ex);
        }
    }

    /** Whether the IDE has started so far that it takes calls. */
    boolean takesCalls() throws IdeFailedException, InterruptedException {
        try {
            return within(ANSWER_LIMIT, () -> server.isRegistered(invoker)
                    && Boolean.TRUE.equals(server.getAttribute(invoker, "ApplicationInitialized")));
        } catch (ExecutionException ex) {
            throw failed("say whether it has started", ex);
        }
    }

    /** Asks the IDE to end as a person would, without a question. */
    void exit() throws IdeFailedException, InterruptedException {
        try {
            within(ANSWER_LIMIT, () -> server.invoke(invoker, "exit", new Object[0], new String[0]));
        } catch (ExecutionException ex) {
            throw failed("end", ex);
        }
    }

    /** Begins some calls that belong together. Objects of the IDE can be used until it is closed. */
    Session open() throws IdeFailedException, InterruptedException {
        try {
            final Object id = within(ANSWER_LIMIT, () -> server.invoke(invoker, "newSession", new Object[0], new String[0]));
            return new Session((Integer) id);
        } catch (ExecutionException ex) {
            throw failed("begin a session", ex);
        }
    }

    @Override
    public void close() throws IOException {
        caller.shutdownNow();
        try {
            connector.close();
        } catch (IOException ex) {
            // The IDE has ended first and closed the connection.
        }
        classes.close();
    }

    /** Calls that belong together. */
    final class Session implements AutoCloseable {

        private final int id;

        private Session(int id) {
            this.id = id;
        }

        /** Calls a method of a service of the IDE. */
        @Nullable Object service(Dispatcher dispatcher, @Nullable String plugin, String type, String method,
                @Nullable Object... arguments) throws IdeFailedException, InterruptedException {
            return call("ServiceCall", type + "." + method, id, null, plugin, dispatcher(dispatcher), noLock(), type, method,
                    passed(arguments), null, null, target());
        }

        /** Calls a static method. */
        @Nullable Object statically(Dispatcher dispatcher, @Nullable String plugin, String type, String method,
                @Nullable Object... arguments) throws IdeFailedException, InterruptedException {
            return call("UtilityCall", type + "." + method, id, null, plugin, dispatcher(dispatcher), noLock(), type, method,
                    target(), passed(arguments));
        }

        /** Creates an object inside the IDE. */
        Remote create(@Nullable String plugin, String type, @Nullable Object... arguments)
                throws IdeFailedException, InterruptedException {
            return remote(call("NewInstanceCall", "new " + type, id, null, plugin, dispatcher(Dispatcher.DEFAULT), noLock(),
                    type, target(), passed(arguments)));
        }

        /** Calls a method of an object inside the IDE. */
        @Nullable Object on(Dispatcher dispatcher, Remote object, @Nullable String plugin, String type, String method,
                @Nullable Object... arguments) throws IdeFailedException, InterruptedException {
            return call("RefCall", type + "." + method, id, null, plugin, dispatcher(dispatcher), noLock(), type, method,
                    passed(arguments), object.reference());
        }

        @Override
        public void close() throws IdeFailedException, InterruptedException {
            try {
                within(ANSWER_LIMIT, () -> server.invoke(invoker, "cleanup", new Object[] {id}, new String[] {"int"}));
            } catch (ExecutionException ex) {
                throw failed("end a session", ex);
            }
        }

        private @Nullable Object call(String kind, String what, @Nullable Object... values)
                throws IdeFailedException, InterruptedException {
            try {
                final Object call = type("transport." + kind).getConstructors()[0].newInstance(values);
                final Object result = within(ANSWER_LIMIT,
                        () -> server.invoke(invoker, "invoke", new Object[] {call}, new String[] {CALL}));
                return result == null ? null : read(result, "value");
            } catch (ExecutionException ex) {
                throw failed("call " + what, ex);
            } catch (ReflectiveOperationException | IllegalArgumentException ex) {
                throw unknownVersion(ex);
            }
        }
    }

    /** An enumeration value that travels to the IDE, such as a mouse button. */
    Object constant(String type, String name) throws IdeFailedException {
        try {
            return type(type).getMethod("valueOf", String.class).invoke(null, name);
        } catch (ReflectiveOperationException ex) {
            throw unknownVersion(ex);
        }
    }

    /** The object that an answer refers to. */
    static Remote remote(@Nullable Object answer) throws IdeFailedException {
        if (answer == null) {
            throw new IdeFailedException("The IDE has no such object");
        }
        return new Remote(answer);
    }

    /** The objects of an answer that is a list. */
    static List<Remote> remotes(@Nullable Object answer) throws IdeFailedException {
        final List<Remote> remotes = new ArrayList<>();
        if (answer != null) {
            for (final Object item : (List<?>) required(answer, "items")) {
                remotes.add(new Remote(item));
            }
        }
        return remotes;
    }

    /** A value of an object that has traveled to this side. */
    static Object required(Object object, String accessor) throws IdeFailedException {
        try {
            final Object value = read(object, accessor);
            if (value != null) {
                return value;
            }
        } catch (ReflectiveOperationException ex) {
            throw unknownVersion(ex);
        }
        throw new IdeFailedException("The IDE's answer has no " + accessor + ": " + object);
    }

    private static @Nullable Object read(Object object, String accessor) throws ReflectiveOperationException {
        final Method method = object.getClass().getMethod(accessor);
        return method.invoke(object);
    }

    private static @Nullable Object[] passed(@Nullable Object[] arguments) {
        final @Nullable Object[] passed = new @Nullable Object[arguments.length];
        for (int i = 0; i < arguments.length; i++) {
            passed[i] = arguments[i] instanceof Remote remote ? remote.reference() : arguments[i];
        }
        return passed;
    }

    private Object dispatcher(Dispatcher dispatcher) throws IdeFailedException {
        return constant("OnDispatcher", dispatcher.name());
    }

    private Object noLock() throws IdeFailedException {
        return constant("LockSemantics", "NO_LOCK");
    }

    /** The IDE itself, since it is not divided into a client and a server. */
    private Object target() throws IdeFailedException {
        return constant("RdTarget", "FRONTEND");
    }

    private Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(MODEL + name, true, classes);
    }

    private <T> T within(Duration limit, Callable<T> call)
            throws ExecutionException, IdeFailedException, InterruptedException {
        try {
            return caller.submit(call).get(limit.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException ex) {
            throw new IdeFailedException("The IDE did not answer within " + limit.toSeconds() + " s", ex);
        }
    }

    private static IdeFailedException failed(String what, ExecutionException ex) {
        Throwable cause = ex.getCause() == null ? ex : ex.getCause();
        if (cause instanceof RuntimeMBeanException wrapper) {
            cause = wrapper.getTargetException();
        }
        return new IdeFailedException("The IDE could not " + what + ": " + cause, cause);
    }

    private static IdeFailedException unknownVersion(Exception ex) {
        final Throwable cause = ex instanceof InvocationTargetException && ex.getCause() != null ? ex.getCause() : ex;
        return new IdeFailedException("The remote control of this IDE version is not known: " + cause, cause);
    }

    private static URL url(Path library) {
        try {
            return library.toUri().toURL();
        } catch (MalformedURLException ex) {
            throw new IllegalArgumentException(ex);
        }
    }
}
