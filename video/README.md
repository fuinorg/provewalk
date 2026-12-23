# video

Turns a recorded presentation in the terminal into a narrated video. This is a first version outside of the `provewalk`
command. It needs Python 3 with PyGObject, VTE 2.91, cairo, and PyYAML, and also `ffmpeg` and `xvfb-run`.

1. Record `provewalk present <journey>` in a terminal of 110 x 30 characters:
   `script --logging-format classic --log-out j.out --log-timing j.timing`.
2. `speak.py` lets ElevenLabs speak the explanations. Only their text is sent, and what was spoken before is kept.
3. `render.py` draws the terminal, bubbles, and skipped waiting time, and adds speech, subtitles, and chapters.

One recording serves all languages, and a changed explanation needs no new one. The marks of `RecordingMark` in the
recording say where each step begins and when the viewer waits. Hidden steps are not supported yet.
