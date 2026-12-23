package org.fuin.provewalk.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BindingsTest {

    private final List<String> closed = new ArrayList<>();

    private final class Closing implements Runnable, AutoCloseable {

        private final String name;

        private Closing(String name) {
            this.name = name;
        }

        @Override
        public void run() {
            // Only its end matters here.
        }

        @Override
        public void close() throws IOException {
            closed.add(name);
            throw new IOException(name + " is stuck");
        }
    }

    @Test
    void closesEverySurfaceThatWasUsedAlsoIfOneFails() {
        final Bindings.OpenSurfaces surfaces = Bindings.builder()
                .surface("a", Runnable.class, timeline -> new Closing("a"))
                .surface("b", Runnable.class, timeline -> new Closing("b"))
                .surface("unused", Runnable.class, timeline -> new Closing("unused"))
                .surface("plain", Runnable.class, timeline -> () -> { })
                .build().open((event, details) -> { });
        for (final String name : List.of("a", "b", "plain")) {
            surfaces.surface(Runnable.class, name);
        }

        assertThatThrownBy(surfaces::close).as("no failure is swallowed").isInstanceOf(IOException.class)
                .satisfies(ex -> assertThat(ex.getSuppressed()).as("both failures").hasSize(2));
        assertThat(closed).as("the surfaces that were used").containsExactlyInAnyOrder("a", "b");
    }

    @Test
    void readsAResultThatNoEarlierModuleNeedsToHaveSaved() {
        final Bindings bindings = Bindings.builder().build();
        final Context context = new Context(null, Map.of("known", "value"), bindings, bindings.open((event, details) -> { }),
                (name, value) -> { }, resource -> { });

        assertThat(context.findResult("known")).as("a saved result").contains("value");
        assertThat(context.findResult("other")).as("a module can begin a journey").isEmpty();
        assertThatThrownBy(() -> context.result("other")).as("a module that depends on it")
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("\"other\"");
    }
}
