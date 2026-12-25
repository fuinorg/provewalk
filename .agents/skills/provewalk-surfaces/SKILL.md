---
name: provewalk-surfaces
description: How to extend Provewalk itself - what belongs into it, how a surface acts, waits and records, windows on a display of their own, reading an app through its accessibility, and testing without the real program. Use before adding or changing a surface, the display, the runner or the video module in this repository.
---

# provewalk-surfaces

A surface is the way a person acts on a product: a terminal, an IDE, a window. The modules are listed in
[Building](../../../doc/11-building.md), and each one says in its README what it can do and what it needs.

These are the rules for new code. Where existing code differs, report it, and change it only when the task covers it.

## What belongs here

- **Only what a second, different product could use as it is.** A name, a path, a text or a time limit of one product stays
  in the project that uses Provewalk.
- **The core knows no surface.** Surfaces depend on the core, those with a window also on `display`, and never on each
  other.
- **A project replaces a surface in its tests**, so each one with a window has a small interface for that, as `IdeUi` and
  `AppUi` are.

## Acting and waiting

- **A surface does what a person can do**: type, click, read. It uses no back door that would let a journey pass although a
  person could not go on.
- **It waits for what a person waits for**, always with a limit, and never sleeps for a fixed time. A program that has not
  written anything yet is not at rest.
- **It clicks only what stands still and can be used**, and never takes the click itself for its effect.
- **What nobody expects ends the run**: an unknown dialog is reported, never answered.
- **A failure says what was looked for and what was there instead**, with the last output or a picture.

## Windows

- **No window ever opens on the desktop of the person who runs the journey.** Programs with a window run on a
  `VirtualDisplay`, with a session and a configuration of their own.
- **A desktop app is read through what it tells a screen reader**, an IDE through the remote control of JetBrains. What has no accessible name cannot be found, which is a
  finding for the product.
- **The screen is 1920 x 900**, so that a video has room for the explanation above and the subtitles below.

## Recording

- **Every act is written to the timeline**, a click with its position. A secret answer never is. `App.fill` has no
  secret form and records its text, so no secret goes through it.
- **For a viewer, `RecordingMark` says in the recording** where a step begins, where the viewer waits and which screen counts.
  The video module relies on these marks, so a new one needs a change there, too.
- **A test run records no screen and loses no time** for a viewer.

## Ending

- **A surface ends every program it has started**, also after a failure and an interrupt, and only those.
- **What is started runs until its owner closes it.** `RunFiles` refuses to resume or clean while a process of the run lives.

## Tests

- **The tests replace the program with a small one and prove the surface, not the program.** Try a change against the real
  program as well, and say with which version.
- **They run without a screen.** One that needs a program such as `ffmpeg` is skipped where it is missing; name it in the
  report.
