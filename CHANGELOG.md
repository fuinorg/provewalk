# Change Log

Release notes for Provewalk.

### [0.1.0] (unreleased)

- Initial project setup
- Snapshots are published to the snapshot repository of Maven Central
- Core: module contract, journey validation, runner, checkpoint, and timeline
- IntelliJ surface: starts an IDE with the plugins under test and works with it. A presentation records its screen for a video
- IntelliJ surface: `Ide.fill` replaces the text of a field
- Desktop surface, first for Flutter apps on Linux: works with the app as it is shipped
- Desktop surface: pastes and types what must not be saved with the run, presses keys, and turns the wheel
- A run that stops keeps the last text of its terminal in `terminal.txt`
- CLI surface, and the `provewalk` command with `check`, `run`, `present`, `resume`, and `clean`
- Video: `provewalk render` makes narrated videos from a recorded run
- Example project, and a guide for testing your own software and making a video of it
