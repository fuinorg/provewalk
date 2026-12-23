package org.fuin.provewalk.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class ModuleCatalogTest {

    private abstract static class Empty implements Module {

        @Override
        public Entry entry(Context context) {
            return Entry.none();
        }

        @Override
        public void act(Context context) {
            // Nothing.
        }

        @Override
        public Outcome outcome(Context context) {
            return Outcome.lasting("always", () -> true);
        }
    }

    private static final class NoStep extends Empty {
    }

    @Step("same {a} and {a}")
    private static final class Repeated extends Empty {
    }

    @Step("acts on {surface}")
    private static final class SurfaceWithoutType extends Empty {
    }

    @Step(value = "acts", surface = Runnable.class)
    private static final class TypeWithoutSurface extends Empty {
    }

    @Step("costs (about) {amount}?")
    private static final class HTTPServerCheck2Run extends Empty {
    }

    @Test
    void refusesModulesThatBreakTheContract() {
        assertRefused("no @Step", new NoStep());
        assertRefused("repeated parameter", new Repeated());
        assertRefused("or neither", new SurfaceWithoutType());
        assertRefused("or neither", new TypeWithoutSurface());
        assertRefused("More than one module", new HTTPServerCheck2Run(), new HTTPServerCheck2Run());
    }

    @Test
    void takesTheSentenceLiterallyAndNamesTheModule() {
        final ModuleCatalog catalog = ModuleCatalog.of(new HTTPServerCheck2Run());

        assertThat(catalog.find("costs about 5?")).as("without the quotes it is another sentence").isEmpty();
        assertThat(catalog.find("costs (about) \"5 francs\"?")).as("special characters mean themselves")
                .singleElement().satisfies(match -> {
            assertThat(match.definition().id()).as("the name of the class in words")
                    .isEqualTo("http-server-check2-run");
            assertThat(match.values()).as("the value without its quotes").containsEntry("amount", "5 francs");
        });
    }

    private static void assertRefused(String message, Module... modules) {
        assertThatIllegalArgumentException().isThrownBy(() -> ModuleCatalog.of(modules)).withMessageContaining(message);
    }
}
