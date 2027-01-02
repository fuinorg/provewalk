# Provewalk Video

Makes narrated videos from a recorded run: the pictures, a voice, subtitles, and chapters. It contains the
`provewalk render` command and depends on the core. A project that makes no videos does not need it.

- `RecordedRunVideos` makes one video per language in which the journey is explained.
- `SpeechProvider` is the interface of the voice. `ElevenLabs` is the first one, and another one is registered as a
  `ServiceLoader` service.

It needs `ffmpeg`, and the fonts *DejaVu Sans Mono* and *Ubuntu Sans*. Without them, it takes others that Java has.

## Making a video

1. Record `provewalk present <journey>` in a terminal of 110 x 30 characters:
   `script --logging-format classic --log-out recording.out --log-timing recording.timing`.
2. Put both files into the directory of the run, `runs/<run>`.
3. Name the voice of every language beside the explanations, in `voice.<language>.yaml`:

   ```yaml
   provider: elevenlabs
   voice: <the id of the voice>
   ```

4. Call `provewalk render <run>`, with the key of ElevenLabs in the environment variable `ELEVENLABS_API_KEY`. For a run of
   another computer, copy its directory and add the journey: `provewalk render <run> <journey>`.

The videos and their subtitles lie in the directory of the run afterwards, with one picture per explanation in
`pictures`. Only the text of the explanations is sent to the provider. What was spoken is kept in `runs/speech`, so the same
text is paid for only once.

One recording serves all languages, and a changed explanation needs no new one. The marks of `RecordingMark` in the
recording say where each step begins and when the viewer waits.

## Another screen

A surface with a screen of its own, such as an IDE, records that screen itself. This recording is put into the directory of
the run as `recording.mkv`. It is 1920 x 900 pixels, and its times are those of the clock. The video turns to it where the
marks say so and shows it in its own size, with a circle around each click. Skipped waiting is marked as in the terminal.
Where nothing moves, the picture stays until the speech has ended, and 1.5 seconds if nobody speaks.

A journey with several such screens gives each a name with `Viewer.at(name)`. Its recording is then `recording-<name>.mkv`.

Subtitles are off until the viewer turns them on. The explanation stands above the picture, since players show them at the
bottom. That part of the video stays empty.

## Good to know

- What the cells of the terminal contain is known by [JediTerm](https://github.com/JetBrains/jediterm) (LGPL 3.0), the
  terminal of IntelliJ. It is not on Maven Central, so the build also reads the
  [repository of JetBrains](https://packages.jetbrains.team/maven/p/ij/intellij-dependencies). That is why this is a module of
  its own.
- Hidden steps are not supported yet.
