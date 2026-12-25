package org.fuin.provewalk.video;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.fuin.provewalk.core.VideoRefusedException;
import org.jspecify.annotations.Nullable;

/** Speaks explanations in one language and keeps what was spoken, so that the same text is paid for only once. */
final class Narrator {

    /** Content of {@code voice.<language>.yaml}. */
    private record Voice(@Nullable String provider, @Nullable String voice) {
    }

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    /** Enough for a name that no other text has. */
    private static final int NAME_LENGTH = 16;

    private final SpeechProvider provider;

    private final String voice;

    private final String language;

    private final Map<String, String> pronunciation;

    private final Path folder;

    private Narrator(SpeechProvider provider, String voice, String language, Map<String, String> pronunciation, Path folder) {
        this.provider = provider;
        this.voice = voice;
        this.language = language;
        this.pronunciation = pronunciation;
        this.folder = folder;
    }

    /**
     * Reads who speaks a language, and how.
     *
     * @param explanations Directory with the explanations.
     * @param folder Where speech is kept.
     */
    static Narrator of(Path explanations, String language, List<SpeechProvider> providers, Path folder)
            throws IOException, VideoRefusedException {
        final Path file = explanations.resolve("voice." + language + ".yaml");
        if (!Files.exists(file)) {
            throw new VideoRefusedException("Nobody speaks \"" + language + "\": " + file + " is missing. It names the provider"
                    + " (" + names(providers) + ") and the voice");
        }
        final Voice voice = read(file, new TypeReference<>() { });
        if (voice.voice() == null || voice.voice().isBlank()) {
            throw new VideoRefusedException(file + " names no voice");
        }
        final SpeechProvider provider = providers.stream().filter(each -> each.name().equals(voice.provider())).findFirst()
                .orElseThrow(() -> new VideoRefusedException(file + " names the provider \"" + voice.provider()
                        + "\", but there is only: " + names(providers)));
        final Path words = explanations.resolve("pronunciation." + language + ".yaml");
        final Map<String, String> pronunciation = Files.exists(words) ? read(words, new TypeReference<>() { }) : Map.of();
        for (final Map.Entry<String, String> word : pronunciation.entrySet()) {
            if (word.getKey().isBlank() || word.getValue() == null || word.getValue().isBlank()) {
                throw new VideoRefusedException(words + ": every line must be a word and its spelling for the voice");
            }
        }
        return new Narrator(provider, voice.voice(), language, pronunciation, folder);
    }

    /** The file with a spoken text. It is spoken only if it was not before. */
    Path speak(String text) throws IOException, InterruptedException {
        final String spoken = spelled(text);
        final Path file = folder.resolve(name(spoken) + ".mp3");
        if (!Files.exists(file)) {
            Files.createDirectories(folder);
            final Path next = Files.createTempFile(folder, "speech", ".tmp");
            try {
                Files.write(next, provider.speak(spoken, voice, language));
                Files.move(next, file, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(next);
            }
        }
        return file;
    }

    /** The text as the voice gets it. Only whole words are replaced. */
    String spelled(String text) {
        if (pronunciation.isEmpty()) {
            return text;
        }
        final String words = pronunciation.keySet().stream().sorted(Comparator.comparingInt(String::length).reversed())
                .map(Pattern::quote).collect(Collectors.joining("|"));
        return Pattern.compile("(?<!\\w)(" + words + ")(?!\\w)", Pattern.UNICODE_CHARACTER_CLASS).matcher(text)
                .replaceAll(found -> Matcher.quoteReplacement(pronunciation.getOrDefault(found.group(), found.group())));
    }

    private String name(String spoken) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    String.join("\n", provider.model(), voice, language, spoken).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, NAME_LENGTH);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Every Java has SHA-256", ex);
        }
    }

    private static <T> T read(Path file, TypeReference<T> type) throws IOException, VideoRefusedException {
        try {
            final @Nullable T content = YAML.readValue(Files.readString(file), type);
            if (content == null) {
                throw new VideoRefusedException(file + " is empty");
            }
            return content;
        } catch (JsonProcessingException ex) {
            throw new VideoRefusedException(file + ": " + ex.getMessage());
        }
    }

    private static String names(List<SpeechProvider> providers) {
        return providers.stream().map(SpeechProvider::name).sorted().collect(Collectors.joining(", "));
    }
}
