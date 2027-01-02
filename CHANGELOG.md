# Change Log

Release notes for Provewalk.

### [0.1.0] (unreleased)

- Initial project setup
- Snapshots are published to the snapshot repository of Maven Central
- Core: module contract, journey validation, runner, checkpoint, and timeline
- IntelliJ surface: starts an IDE with the plugins under test and works with it. A presentation records its screen for a video
- IntelliJ surface: `Ide.fill` replaces the text of a field
- IntelliJ surface: `Ide.open` shows a file at a line
- IntelliJ surface: opens dialogs of the IDE itself, whose controls are found by what a screen reader calls them
- IntelliJ surface: the IDE has a light look, so that its pictures are easier to read
- Desktop surface, first for Flutter apps on Linux: works with the app as it is shipped
- Desktop surface: pastes and types what must not be saved with the run, presses keys, and turns the wheel
- Desktop surface: reads the page in a browser
- A run that stops keeps the last text of its terminal in `terminal.txt`
- CLI surface, and the `provewalk` command with `check`, `run`, `present`, `resume`, and `clean`
- Video: `provewalk render` makes narrated videos from a recorded run
- Video: a journey can show several programs with windows, each on a screen of its own
- Video: an explanation can show a picture of its own before a step
- Video: an explanation can begin with the screen that its step opens
- Video: subtitles are off until the viewer turns them on
- Video: a window in which nothing moves is shown only as long as somebody speaks
- Example project, and a guide for testing your own software and making a video of it
