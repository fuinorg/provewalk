package org.fuin.provewalk.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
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
}
