package org.fuin.provewalk.video;

import java.io.IOException;

/**
 * A service that speaks a text. The implementation is registered as a {@link java.util.ServiceLoader} service and chosen by
 * its name in the file {@code voice.<language>.yaml} beside the explanations. It must not act when it is created.
 */
public interface SpeechProvider {

    /** Its name in {@code voice.<language>.yaml}. */
    String name();

    /**
     * What besides text, voice, and language decides how it sounds, such as a model. No other provider has the same. With
     * another one, everything is spoken anew.
     */
    String model();

    /**
     * Speaks a text. Its key, if it needs one, comes from the environment.
     *
     * @param voice Voice as the service names it.
     * @param language Two letters, such as {@code en}.
     * @return An audio file in a format that ffmpeg reads.
     * @throws IOException The service does not answer or refuses, with its own words in the message.
     */
    byte[] speak(String text, String voice, String language) throws IOException, InterruptedException;
}
