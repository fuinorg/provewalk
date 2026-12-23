package org.fuin.provewalk.core;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** The readers, surface implementations, and cleaners that are available to modules. */
public final class Bindings {

    private record SurfaceKey(Class<?> type, String name) {
    }

    private final Map<Class<?>, Object> readers;

    private final Map<SurfaceKey, Function<Timeline, ?>> surfaces;

    private final Map<String, Cleaner> cleaners;

    private Bindings(Builder builder) {
        this.readers = Map.copyOf(builder.readers);
        this.surfaces = Map.copyOf(builder.surfaces);
        this.cleaners = Map.copyOf(builder.cleaners);
    }

    /** Starts with no readers and no surfaces. */
    public static Builder builder() {
        return new Builder();
    }

    /** Names of all surfaces that implement the interface, in alphabetical order. */
    Set<String> surfaceNames(Class<?> type) {
        final Set<String> names = new TreeSet<>();
        surfaces.keySet().stream().filter(key -> key.type().equals(type)).forEach(key -> names.add(key.name()));
        return names;
    }

    <T> T reader(Class<T> type) {
        final Object reader = readers.get(type);
        if (reader == null) {
            throw new IllegalStateException("No reader is bound for " + type.getName());
        }
        return type.cast(reader);
    }

    Cleaner cleaner(String type) {
        final Cleaner cleaner = cleaners.get(type);
        if (cleaner == null) {
            throw new IllegalStateException("No cleaner is bound for \"" + type + "\"");
        }
        return cleaner;
    }

    /** Opens the surfaces of one run. */
    OpenSurfaces open(Timeline timeline) {
        return new OpenSurfaces(timeline);
    }

    /**
     * Creates each surface when it is first used and keeps it for the rest of the run. At its end, a surface that is
     * {@link AutoCloseable} is closed.
     */
    final class OpenSurfaces implements AutoCloseable {

        private final Timeline timeline;

        private final Map<SurfaceKey, Object> opened = new HashMap<>();

        private OpenSurfaces(Timeline timeline) {
            this.timeline = timeline;
        }

        <T> T surface(Class<T> type, String name) {
            final SurfaceKey key = new SurfaceKey(type, name);
            @Nullable Object surface = opened.get(key);
            if (surface == null) {
                final Function<Timeline, ?> factory = surfaces.get(key);
                if (factory == null) {
                    throw new IllegalStateException("No surface \"" + name + "\" is bound for " + type.getName());
                }
                surface = factory.apply(timeline);
                opened.put(key, surface);
            }
            return type.cast(surface);
        }

        /** Closes every surface, also if one of them fails. */
        @Override
        public void close() throws IOException {
            final IOException failed = new IOException("A surface could not be closed");
            for (final Object surface : opened.values()) {
                if (surface instanceof AutoCloseable closeable) {
                    try {
                        closeable.close();
                    } catch (Exception ex) {
                        failed.addSuppressed(ex);
                    }
                }
            }
            opened.clear();
            if (failed.getSuppressed().length > 0) {
                throw failed;
            }
        }
    }

    /** Collects readers, surfaces, and cleaners. */
    public static final class Builder {

        private final Map<Class<?>, Object> readers = new LinkedHashMap<>();

        private final Map<SurfaceKey, Function<Timeline, ?>> surfaces = new LinkedHashMap<>();

        private final Map<String, Cleaner> cleaners = new LinkedHashMap<>();

        private Builder() {
        }

        /** Binds the only implementation of a reader. */
        public <T> Builder reader(Class<T> type, T reader) {
            if (readers.putIfAbsent(type, reader) != null) {
                throw new IllegalArgumentException("Reader is already bound: " + type.getName());
            }
            return this;
        }

        /**
         * Binds one implementation of a surface interface.
         *
         * @param name Name used in journeys, such as {@code cli}.
         * @param type Interface through which modules act.
         * @param factory Creates the implementation for a run. It reports what it does to the given timeline. If the
         *     implementation is {@link AutoCloseable}, it is closed when the run ends or stops.
         */
        public <T> Builder surface(String name, Class<T> type, Function<Timeline, ? extends T> factory) {
            if (surfaces.putIfAbsent(new SurfaceKey(type, name), factory) != null) {
                throw new IllegalArgumentException("Surface \"" + name + "\" is already bound: " + type.getName());
            }
            return this;
        }

        /** Binds what removes resources of a type that modules register with {@link Context#creates}. */
        public Builder cleaner(String type, Cleaner cleaner) {
            if (cleaners.putIfAbsent(type, cleaner) != null) {
                throw new IllegalArgumentException("Cleaner is already bound: " + type);
            }
            return this;
        }

        /** Creates the bindings. */
        public Bindings build() {
            return new Bindings(this);
        }
    }
}
