# Provewalk Desktop Surface

Works with a desktop app as a person would: it clicks, types, and reads what is shown. It was made for apps built with
Flutter and works with **the app as it is shipped**, without a test build. It depends on the core and on
[display](../display).

- `RunningApp` starts the app on a virtual display with a D-Bus session and an open, empty keyring of its own. It needs Linux,
  `Xvfb`, `openbox`, `dbus-daemon`, `gnome-keyring-daemon`, `gdbus`, `xdotool`, and the package `at-spi2-core`. Pasting
  also needs `xclip`.
- `App` waits for what a person waits for, clicks only what stands still and can be used, and records every click with its
  position.
- What must not be saved with a run goes through `pasteUnsaved` and `enterUnsaved`: neither the timeline nor a failure names it.
  A picture or a video still shows what the app shows.
- `Element` is what the app tells a screen reader: a role, a label, a value, and a place. **What has no accessible name cannot
  be found**, so a journey also shows what is missing for people who use a screen reader.
- For a project's own tests, `AppUi` is the interface to replace.

## How it reads the app

It asks over D-Bus what the app tells screen readers (AT-SPI). Of a browser it reads the page, not the bars around it.
Firefox was tried, started with a profile of its own and the page's address.

A Flutter app on Linux stops for 25 seconds whenever somebody asks where one of its elements is, because it asks its own
window over D-Bus and waits for itself. So `RunningApp` takes the window's part on that bus and answers, and the app
goes on.

D-Bus is spoken by [dbus-java](https://github.com/hypfvieh/dbus-java), which logs with SLF4J. Without a logger of its own, a
project adds `slf4j-nop`, or SLF4J writes a warning into the terminal.

## Good to know

- A click waits until a button can be used, and says so when it stays disabled. Everything else counts as usable. Check the
  effect of a click, never the click.
- A text field loses its label as soon as it has a value.
- A long list shows only the part near the screen. Search in it before you look for a row.
