# Getting started

How to test your own software with Provewalk, and how to make a narrated video of it.

- **Provewalk is the tool.** It reads the journey, plays it step by step, saves the progress, and makes the video. It knows
  nothing of your software.
- **Your project knows your software.** It says in Java how a person does something, and how to see that it worked.
- **The [example](../example/README.md) is such a project**, for a tiny program that keeps notes. You copy it and replace its
  parts by your own.

You need Linux, JDK 21 or later, and Maven. A video also needs `ffmpeg` and an account at
[ElevenLabs](https://elevenlabs.io) for the voice.

## 1. Run the example

Copy the folder [`example`](../example) out of this repository, and run this in the copy:

```sh
mvn package
./provewalk run journeys/keep-notes.feature
```

You see each step pass:

```text
Keep notes
  passed  there are no notes yet (0.1 s)
  passed  the person writes the note "Buy milk" on cli (0.0 s)
  passed  the person writes the note "Call Anna" on cli (0.0 s)
  passed  the person lists the notes on cli (0.0 s)
  passed  the note "Buy milk" is still there (0.0 s)
PASSED, saved in runs/20261225-183953-keep-notes
```

The notes are still there now. Remove them with the name of the run: `./provewalk clean 20261225-183953-keep-notes`.

## 2. Write down what a person does

Begin with the sentences, not with the code. One file is one journey, with one scenario:

```gherkin
Feature: Keep notes

  Scenario: An older note survives a newer one
    Given there are no notes yet
    When the person writes the note "Buy milk" on cli
    And the person writes the note "Call Anna" on cli
    And the person lists the notes on cli
    Then the note "Buy milk" is still there
```

Choose something that a person really does with your software, from the beginning to a result that matters to them.

## 3. Write the code behind each sentence

Each sentence calls a class with three parts:

```java
@Step(value = "the person writes the note {note} on {surface}", surface = NotesSurface.class)
final class WriteNote implements Module {

    public Entry entry(Context context) {       // What must be true before?
        return Entry.require("the note does not exist yet", () -> !exists(context));
    }

    public void act(Context context) throws Exception {       // What does the person do?
        context.surface(NotesSurface.class).write(context.value("note"));
    }

    public Outcome outcome(Context context) {       // What must be true afterward?
        return Outcome.lasting("the note is kept", () -> exists(context));
    }

    private static boolean exists(Context context) throws Exception {       // Read from the file, not from the program
        return context.reader(NotesFile.class).notes().contains(context.value("note"));
    }
}
```

One class serves every sentence of its kind, so `"Buy milk"` and `"Call Anna"` need no code of their own.

**Say where the person acts.** `on cli` selects the class that works in the terminal:

```java
commandLine.run(Command.of("./notes", "add", note)).orThrow();
```

For an IntelliJ-based IDE or a desktop app, use the [IntelliJ surface](../surface-intellij/README.md) or the
[desktop surface](../surface-desktop/README.md) instead.

**Check the result in another way than through the program itself.** The example reads the file in which the notes are kept.
For your software, this can be a database, a file, or an API. If a command only says "done", that proves nothing.

**Register everything in one class.** [`NotesProject`](../example/src/main/java/com/example/notes/NotesProject.java) names the
steps, the readers, the surfaces, and how to clean up. Provewalk finds it through the file in
`src/main/resources/META-INF/services`.

## 4. Check and run it

```sh
./provewalk check journeys/<journey>.feature
./provewalk run journeys/<journey>.feature
```

`check` finds sentences without code and does nothing else. `run` acts for real, so use a test account or a test machine.

A journey begins where its first sentence says. So remove what the last run has left before you start again:
`./provewalk clean <run>`.

**See it fail once.** Break your software on purpose. If the journey still passes, a check is missing.

When a journey stops, it says what was expected and what was found:

```text
  STOPPED the person lists the notes on cli
          during outcome: the list shows every note: expected [Buy milk, Call Anna] but was [Buy milk]
```

Fix the cause, then go on from there with `./provewalk resume <run>`.

## 5. Write what the narrator says

Put a file beside the journey for each language, such as `keep-notes.explain.en.yaml`. It repeats every sentence and adds a
caption (`bubble`) and the spoken text (`speech`):

```yaml
journey: keep-notes
title: Keep your notes in the terminal
steps:
  - step: there are no notes yet
    bubble: We start with nothing
    speech: >
      I often forget small things. So I write them down where I work anyway, in the terminal.
```

Say why the person does something. What they do is already in the picture.

Name the voice in `voice.en.yaml`. You find its id at ElevenLabs:

```yaml
provider: elevenlabs
voice: <the id of the voice>
```

`./provewalk check` also tells you when these texts no longer fit the journey.

## 6. Make the video

1. Clean up the last run, open a terminal, and record the journey. `present` types the commands at the pace of a viewer:

   ```sh
   script --logging-format classic --log-out recording.out --log-timing recording.timing \
     --command "stty rows 30 cols 110; ./provewalk present journeys/keep-notes.feature"
   ```

2. Move the recording into the folder of the run, which the last line names:

   ```sh
   mv recording.out recording.timing runs/<run>/
   ```

3. Put the key of ElevenLabs into the environment variable `ELEVENLABS_API_KEY`, without typing it on a command line, and
   make the video:

   ```sh
   ./provewalk render <run>
   ```

The video `keep-notes.en.mp4` and its subtitles lie in the folder of the run. **If you change only the text, call only
`render` again.** If your software changes, record it again.

`present` needs the method `presentation()` of your project; the example has it. A program with a window records its screen
itself, as [Video](../video/README.md) describes.

## 7. Run it every night

Call `./provewalk run` in a scheduled build, on a fresh machine or account. The exit code is 0 only if every step has
passed. Keep the folder `runs` as the result of the build, and make sure that it holds no secret.

A large project is [Porelo Journeys](https://github.com/porelo-ai/porelo-journeys): it has journeys through the terminal, an
IDE, and a desktop app, with narrated videos, and runs those in the terminal and the IDE every night.

In detail: [Modules](03-modules.md), [Journeys and variants](04-journeys-and-variants.md),
[Runner and resume](05-runner-and-resume.md), [Walkthrough videos](09-walkthrough-videos.md)
