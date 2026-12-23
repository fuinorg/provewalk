# Provewalk IntelliJ Surface

Works with an IntelliJ-based IDE as a person would: it starts the IDE with a project and the plugins under test, clicks,
and reads what is shown. It depends only on the core.

- `RunningIde` starts the IDE on a virtual display of its own, with fresh configuration, caches, and plugins. It needs
  Linux, `Xvfb`, and `openbox`.
- `Ide` waits for what a person waits for and records every click with its position. A dialog that nobody expects is
  never answered and ends the run.
- The IDE is laid out for a video: larger code, differences in one column, and no balloons. Its screen has 1920x900 pixels,
  so that the explanation fits above it and the subtitles below.
- `Viewer` says who watches. For a viewer, the screen is recorded with `ffmpeg`, and the person points before they click
  and leaves time to read. A test run records nothing and loses no time.
- **It speaks the protocol of JetBrains' Driver with the classes of the installed IDE.** So it needs no library that fits
  only one IDE version. It was tried with IntelliJ IDEA 2026.1.
- The remote connection has no authentication. It listens only on this machine, so no other people may use it.
- The tests replace the IDE and its display with small programs, so they prove this module, not the IDE. For a project's
  own tests, `IdeUi` is the interface to replace.
