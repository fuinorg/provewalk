# 09 Walkthrough Videos

Provewalk turns a journey into a narrated video. The journey that proves the product works also explains it. When the
product changes, the video is generated again instead of being recorded and edited by hand.

## 1. Result

- A recording of the real product, not a mock-up
- A clearly visible pointer that moves smoothly to each target and marks every click
- Bubbles that say what is happening and why
- Explanations spoken by an AI voice
- Zoom on small but important details
- Subtitles and one chapter per section

## 2. From journey to video

```text
Explanations -> Speech -> Presentation run -> Recording + Timeline -> Rendering -> Video
```

1. **Speech:** Each explanation is converted to audio first, so its exact length is known.
2. **Presentation run:** The runner plays the journey at a pace that matches the narration.
3. **Recording:** The virtual display is recorded without the system pointer.
4. **Timeline:** The runner writes down what happened when and where on the screen.
5. **Rendering:** Pointer, bubbles, zoom, speech, and subtitles are added from the timeline.

Recording and rendering are separate. A changed bubble or pointer style only needs a new rendering.

**For a terminal, this order is simpler.** Its recording contains what was written and when, not pictures. Rendering draws
the pictures, holds one until its speech has ended, and shortens waiting. So one recording serves all languages, and a
changed explanation needs no new run. `provewalk render` works this way, and the module [`video`](../video/README.md) says how to use it.

## 3. Explanations

Explanations are stored next to the journey, in one file per language. The feature file stays readable, and tests are
not affected.

```yaml
# review-new-code.explain.en.yaml
journey: review-new-code
title: Review an agent's code in IntelliJ
steps:
  - step: the person opens the review of "work" on ide
    bubble: Open the waiting change
    speech: >
      The agent's change is waiting for us. We click it, and IntelliJ shows
      exactly what the agent wrote. Nothing has reached our repository yet.
    zoom: review.diff
  - step: the person approves "work" on ide
    bubble: Approve what you have read
    speech: >
      We like the change, so we approve it. Only this exact commit is passed on.
```

- **Bubble:** a few words, readable at a glance.
- **Speech:** one to three sentences that explain the purpose, not just the click.
- **Before:** an optional bubble and speech about the picture as it is. It stays until they have ended, and only then the
  step begins. With `picture`, the viewer sees a picture of your own meanwhile, such as a table: a PNG file of 1920 x 900
  pixels beside the explanation.
- **Typing:** how many times faster than recorded the step may be typed, such as `3`. It gets only as fast as needed to end
  together with the speech.
- **Switched:** with `switched: true`, bubble and speech begin only when the step shows another screen than the one before,
  such as a browser that has to start first. The wait until then takes at most 1.5 seconds. Without it, they begin with the
  step, which fits a speech that announces the switch.
- **Zoom:** an optional control or region to enlarge.
- **The file repeats every sentence in the order of the journey.** A changed, moved, new, or removed sentence is an error in
  `provewalk check`, and `provewalk present` does not start. A changed sentence is shown beside the old one, so that
  somebody looks whether the speech is still right. `provewalk run` does not need explanations.
- **A sentence with placeholders** is repeated with its placeholders.
- `hidden: true` instead of bubble and speech marks a sentence that the viewer does not see.
- **Pronunciation:** `pronunciation.<language>.yaml` beside the explanations names words that the voice gets in another
  spelling, such as `utils4j: "Utils for Jay"`. It covers product names and technical terms. Bubbles and subtitles keep
  the original.
- **Voice:** `voice.<language>.yaml` beside the explanations names the provider and the voice.

Steps that only prepare the environment can be hidden. They run before the recording starts.

## 4. Presentation run

| Aspect | Test run | Presentation run |
|---|---|---|
| Speed | As fast as possible | Matches the narration |
| Command line | Runs commands directly | Types commands into a visible terminal |
| Pointer | Not needed | Path and clicks are written to the timeline |
| Outcomes | Verified | **Verified in the same way** |
| Result | Report | Report, recording, and timeline |

If a module fails, no video is produced. A presentation run never counts as acceptance, because its timing differs from
a test run.

**The visible terminal** is the one in which `provewalk present` runs. The runner draws the prompt and types each command,
and the command itself runs in this terminal and writes to it directly. A project adds scenes before and after a module,
such as a command that shows a result to the viewer. The outcome is still verified by the readers.

**Waiting periods**, such as an IDE starting, are shortened in the rendering. The video shows that time was skipped.
A window in which nothing moves for longer than 1.5 seconds is shortened, too, as far as nobody speaks meanwhile.

## 5. Timeline

```json
{"at": 41.20, "module": "open-review", "event": "speech", "file": "en/open-review.wav", "duration": 9.4}
{"at": 44.05, "module": "open-review", "event": "move", "target": {"x": 96, "y": 212, "width": 310, "height": 24}}
{"at": 44.90, "module": "open-review", "event": "click", "target": {"x": 96, "y": 212, "width": 310, "height": 24}}
```

Each surface reports the position of the element it uses:

| Surface | Source of the position |
|---|---|
| `cli` | Terminal window and current line |
| `ide` | Component bounds from the IDE |
| `desktop` | Control interface |
| `web` | Element bounds from the browser |

The runner writes timeline events in every run. Test runs therefore use the same mechanism for their reports, and
surfaces need no separate version for videos.

## 6. Technology

| Part | Choice |
|---|---|
| Display | Xvfb with a fixed resolution of 1920 x 900, which leaves room for the explanation above and the subtitles below |
| Recording | `ffmpeg`, directly from the virtual display |
| Pointer, bubbles, zoom | Drawn as overlays from the timeline and combined with `ffmpeg` |
| Speech | Replaceable text-to-speech provider; the audio is cached by text, voice, and language |
| Subtitles, chapters | Generated from the explanations and the timeline |

If a journey uses several machines, each one is recorded separately, and the recordings are combined in the rendering.

## 7. Honesty and privacy

- If a scripted agent replaces a real AI, the video says so in a visible note.
- Skipped waiting time is marked.
- Videos use presentation identities and neutral names. No personal data, tokens, hostnames, or private paths are
  visible.
- Only the explanation texts are sent to a text-to-speech provider. Its key comes from the secret store.
- Every video says in its metadata that the voice is generated by AI, and so does the page that shows it. Where the
  publishing platform asks for it, it is declared there, too.
- A person watches every video before it is published.
