package org.fuin.provewalk.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.fuin.provewalk.core.VideoRefusedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NarratorTest {

    @TempDir
    private Path directory;

    private final List<String> asked = new ArrayList<>();

    private final SpeechProvider provider = new SpeechProvider() {
        @Override
        public String name() {
            return "stand-in";
        }

        @Override
        public String model() {
            return "one";
        }

        @Override
        public byte[] speak(String text, String voice, String language) throws IOException {
            asked.add(voice + " " + language + " " + text);
            if (text.equals("fail")) {
                throw new IOException("no more credit");
            }
            return new byte[] {1};
        }
    };

    @Test
    void speaksATextOnlyOnceAndWordsAsTheVoiceNeedsThem() throws Exception {
        voice("provider: stand-in\nvoice: anna\n");
        Files.writeString(directory.resolve("pronunciation.en.yaml"), "utils4j: Utils for Jay\nutils: tools\n");

        final Path first = narrator().speak("Open utils4j, not myutils4j.");
        final Path second = narrator().speak("Open utils4j, not myutils4j.");

        assertThat(second).as("the kept speech").isEqualTo(first).hasBinaryContent(new byte[] {1});
        assertThat(asked).as("what the provider was asked").containsExactly("anna en Open Utils for Jay, not myutils4j.");
    }

    @Test
    void keepsNothingOfAFailedSpeech() throws Exception {
        voice("provider: stand-in\nvoice: anna\n");

        assertThatThrownBy(() -> narrator().speak("fail")).as("the words of the provider").hasMessageContaining("no more credit");
        try (var files = Files.list(directory.resolve("speech"))) {
            assertThat(files).as("half a speech would be taken for a whole one").isEmpty();
        }
    }

    @Test
    void saysWhatIsMissing() throws Exception {
        assertThatThrownBy(this::narrator).as("no voice").isInstanceOf(VideoRefusedException.class)
                .hasMessageContaining("voice.en.yaml is missing").hasMessageContaining("stand-in");
        voice("null\n");
        assertThatThrownBy(this::narrator).as("an empty file").isInstanceOf(VideoRefusedException.class)
                .hasMessageContaining("is empty");
        voice("provider: other\nvoice: anna\n");
        assertThatThrownBy(this::narrator).as("an unknown provider").isInstanceOf(VideoRefusedException.class)
                .hasMessageContaining("\"other\"").hasMessageContaining("there is only: stand-in");
        voice("provider: stand-in\nvoice:\n");
        assertThatThrownBy(this::narrator).as("no name of a voice").isInstanceOf(VideoRefusedException.class)
                .hasMessageContaining("names no voice");
    }

    @Test
    void elevenLabsGetsTheKeyAsAHeaderAndItsRefusalIsTold() throws Exception {
        final List<String> requests = new ArrayList<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI() + " " + exchange.getRequestHeaders().getFirst("xi-api-key") + " "
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            final byte[] answer = "speech".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(requests.size() == 1 ? 200 : 401, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
        try {
            final ElevenLabs service = new ElevenLabs(URI.create("http://" + server.getAddress().getHostString() + ":"
                    + server.getAddress().getPort()), "stand-in-key\n");
            assertThat(service.speak("Hello", "anna", "en")).as("the speech").asString(StandardCharsets.UTF_8).isEqualTo("speech");
            assertThat(requests.get(0)).as("the request").startsWith("/v1/text-to-speech/anna?output_format=mp3_44100_128 stand-in-key ")
                    .contains("\"text\":\"Hello\"", "\"language_code\":\"en\"", "\"model_id\":\"eleven_v4\"");
            assertThatThrownBy(() -> service.speak("Hello", "anna", "en")).as("a refusal").isInstanceOf(IOException.class)
                    .hasMessage("ElevenLabs answered 401: speech");
        } finally {
            server.stop(0);
        }
        assertThatThrownBy(() -> new ElevenLabs(URI.create("http://localhost"), "secret\ncomment").speak("Hello", "anna", "en"))
                .as("a key that is no header").isInstanceOf(IOException.class).hasMessageNotContaining("secret");
        assertThatThrownBy(() -> new ElevenLabs(URI.create("http://localhost"), null).speak("Hello", "anna", "en"))
                .as("without a key").hasMessageContaining("ELEVENLABS_API_KEY");
    }

    private void voice(String content) throws IOException {
        Files.writeString(directory.resolve("voice.en.yaml"), content);
    }

    private Narrator narrator() throws Exception {
        return Narrator.of(directory, "en", List.of(provider), directory.resolve("speech"));
    }
}
