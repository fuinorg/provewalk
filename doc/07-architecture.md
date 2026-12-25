# 07 Architecture

## 1. Overview

```text
 Project     Journeys (.feature)   Modules   Readers   environment.json
                      |               |         |             |
 Core        Gherkin parser - Runner - Checkpoint - Report - Cleanup
                      |                                       |
 Plugins     Surfaces: cli, web, desktop, ide, api, mcp    Environments: ssh, vm, container
```

The core knows nothing about a specific product. Everything product-specific lives in the project that uses Provewalk.

## 2. Components

| Component | Content |
|---|---|
| `provewalk-core` | Module contract, runner, checkpoint, report, cleanup |
| `provewalk-cli` | The `provewalk` command |
| `provewalk-junit` | Starts journeys from JUnit; contains no execution logic |
| `provewalk-surface-cli` | Commands run locally or over SSH |
| `provewalk-surface-web` | Browser control |
| `provewalk-display` | A virtual screen for programs with windows, and its recording |
| `provewalk-surface-desktop` | Desktop apps as they are shipped, through accessibility |
| `provewalk-surface-intellij` | IntelliJ-based IDEs |
| `provewalk-surface-api`, `provewalk-surface-mcp` | HTTP and MCP |
| `provewalk-env-*` | Environment providers for virtual machines, containers, and existing machines |
| `provewalk-video` | Presentation runs, recording, speech, rendering |
| `provewalk-control-flutter` | Control interface for desktop apps that accessibility does not reach |

A project depends only on the plugins it needs. A typical project looks like this:

```text
my-product-journeys/
  journeys/        Feature files and explanations
  modules/         Modules and surface implementations
  readers/         Typed readers
  environments/    Environment descriptions
```

## 3. Technology

| Area | Choice |
|---|---|
| Language | Java for the core, modules, and readers |
| Journey notation | Gherkin, read with the Cucumber Gherkin parser; no Cucumber runner |
| Web | Playwright for Java |
| Desktop | AT-SPI, the accessibility interface of Linux, and `xdotool` for the mouse and the keyboard |
| IntelliJ-based IDEs | The protocol of the JetBrains Driver, spoken from Java with the classes of the installed IDE |
| Display on Linux | Xvfb with a fixed resolution |
| Videos | `ffmpeg` and a replaceable text-to-speech provider |
| Data files | JSON with published schemas; YAML for explanations |

The product under test can be written in any language. Modules run in one process, so results are passed directly and a
failure has a single stack trace.

## 4. Desktop surface

The surface works with the app as it is shipped. It reads what the app tells a screen reader, and uses a real mouse and
keyboard.

- Controls are found by the text that a person reads. A journey therefore depends on the language of the app.
- What has no accessible name cannot be found. That is a fault of the app, and naming it helps people as well.
- The app runs on a virtual display with a D-Bus session and a keyring of its own.
- An app built with Flutter needs a small library for the places of its elements, described in the
  [module](../surface-desktop/README.md).

### Control interface in a test build

For an app that this does not reach, such as one with custom drawn controls, a control interface remains the way. It is
not built yet. The app contains a small interface that accepts commands from outside. The test logic stays in Provewalk.

- **Commands:** find an element, tap, enter text, read text, read enabled state, scroll to an element, wait until an
  element appears or disappears, list visible keys, and report an element's position.
- **Elements are found by stable keys**, not by text or position. Keys used by journeys are part of the product's
  contract and are ideally generated from one source for both the app and the modules.
- **Separate entry point:** the interface is compiled only into a test build made from the same sources. A build check
  proves that the shipped package does not contain it.
- **Explicit activation:** it starts only when an environment variable is set and requires a token that is unique to
  the run.
- **Unix socket:** only the user running the app can open it. Remote runners use SSH forwarding.
- **Gaps are closed inside the interface.** A control that generic commands cannot operate, such as an embedded
  terminal, gets its own command in the running app.

Because journeys use a test build, a short **smoke test of the shipped package** complements them: install, start, and
confirm that the main screen appears.

## 5. IDE surface

The surface starts an installed IDE with the plugin under test and operates it through its component tree. It uses the
remote interface that JetBrains made for its Driver and ships inside the IDE.

- Controls are found by a fixed component name that does not depend on visible text or language. The plugin provides
  one for every control used by journeys.
- Every run uses fresh configuration, system, and plugin directories.
- The remote connection has no authentication by default. An IDE therefore runs on a machine without other users, or
  the connection is secured. Parallel IDEs on one machine need separate ports.
- The classes that travel between the two sides are loaded from the installed IDE, so both always have the same version.
  The IDE surface therefore has no JetBrains dependency, neither for building nor in what is published.
- The IDE runs on a virtual display of its own. It must be told to use X11, since it otherwise finds a Wayland desktop
  even if its environment names none.
- What the plugin gives no name, such as the IDE's own Git views, is found by the class of the component. These names can
  change with a new IDE version.

## 6. Feasibility

Prototypes with small test programs and one real IDE plugin show the following:

| Building block | Result |
|---|---|
| Custom runner on the Gherkin parser | Works: skips completed modules, shares a common beginning, rewinds, and rejects unknown sentences before acting. The modules were placeholders. |
| Cucumber as the runner | Not suitable: cannot resume at a step or share steps between variants |
| Control interface in a Flutter release build on Linux | Works: tapping, text entry, scrolling, dialogs, and rejection of unknown keys each passed 10 of 10 times in a small sample app |
| Shipped build without the control interface | Confirmed for the sample app |
| The Driver's protocol with a real plugin under Xvfb | Works: opened a Maven project, clicked rows, buttons, and text, and read trees, a difference, and a dialog with their positions. The IDE was ready in about 30 seconds. |
| A shipped Flutter app under Xvfb through accessibility | Works: a dialog of five pages with a list of 127 rows was filled in with mouse and keyboard. Reading everything that is shown takes less than 0.1 seconds. |
| Image and text recognition for desktop apps | Too fragile for journeys: light text on colored buttons was found 0 of 10 times. Suitable at most for a smoke test. |

**Not yet demonstrated:**

- the control interface in a large real-world app, over SSH forwarding, or with an embedded terminal;
- waiting in screens with continuous animation, where "no more frames" never occurs;
- native keyboard shortcuts and input methods, which the control interface bypasses;
- snapshots at a branch point;
- real modules with entries, readers, and resume working together;
- the web, API, and MCP surfaces, and environment providers;
- recording, overlays, and synchronized speech.
