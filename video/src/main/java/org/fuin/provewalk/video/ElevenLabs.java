package org.fuin.provewalk.video;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.jspecify.annotations.Nullable;

/** Speaks with ElevenLabs. Its key is in the environment variable {@code ELEVENLABS_API_KEY}, and only the text is sent. */
public final class ElevenLabs implements SpeechProvider {

    static final String KEY = "ELEVENLABS_API_KEY";

    private static final URI SERVICE = URI.create("https://api.elevenlabs.io");

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Duration LIMIT = Duration.ofMinutes(2);

    private static final int OK = 200;

    private final URI service;

    private final @Nullable String key;

    /** Created by the {@link java.util.ServiceLoader}. */
    public ElevenLabs() {
        this(SERVICE, System.getenv(KEY));
    }

    ElevenLabs(URI service, @Nullable String key) {
        this.service = service;
        this.key = key;
    }

    @Override
    public String name() {
        return "elevenlabs";
    }

    @Override
    public String model() {
        return "eleven_v4";
    }

    @Override
    public byte[] speak(String text, String voice, String language) throws IOException, InterruptedException {
        if (key == null || key.isBlank()) {
            throw new IOException("ElevenLabs needs its key in the environment variable " + KEY);
        }
        final String header = key.strip();
        // Java would repeat such a key in its error message.
        if (!header.chars().allMatch(character -> character > ' ' && character < 0x7f)) {
            throw new IOException("The key in the environment variable " + KEY + " must be one word");
        }
        final byte[] body = JSON.writeValueAsBytes(Map.of("text", text, "model_id", model(), "language_code", language));
        final HttpRequest request = HttpRequest.newBuilder(service.resolve("/v1/text-to-speech/"
                        + URLEncoder.encode(voice, StandardCharsets.UTF_8) + "?output_format=mp3_44100_128"))
                .header("xi-api-key", header).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        final HttpResponse<byte[]> response = answer(request);
        if (response.statusCode() != OK) {
            throw new IOException("ElevenLabs answered " + response.statusCode() + ": "
                    + new String(response.body(), StandardCharsets.UTF_8));
        }
        if (response.body().length == 0) {
            throw new IOException("ElevenLabs answered without any speech");
        }
        return response.body();
    }

    /** Redirects are not followed, so the key never goes to another host. The limit includes the whole answer. */
    private static HttpResponse<byte[]> answer(HttpRequest request) throws IOException, InterruptedException {
        final HttpClient client = HttpClient.newHttpClient();
        try {
            return client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray())
                    .get(LIMIT.toSeconds(), TimeUnit.SECONDS);
        } catch (ExecutionException ex) {
            throw new IOException("ElevenLabs cannot be reached: " + ex.getCause(), ex);
        } catch (TimeoutException ex) {
            throw new IOException("ElevenLabs has not answered within " + LIMIT.toSeconds() + " seconds", ex);
        } finally {
            client.shutdownNow();
        }
    }
}
