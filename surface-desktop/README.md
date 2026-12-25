# Provewalk Desktop Surface

Works with a desktop app as a person would: it clicks, types, and reads what is shown. It was made for apps built with
Flutter and works with **the app as it is shipped**, without a test build. It depends on the core and on
[display](../display).

- `RunningApp` starts the app on a virtual display with a D-Bus session and an open, empty keyring of its own. It needs Linux,
  `Xvfb`, `openbox`, `dbus-daemon`, `gnome-keyring-daemon`, `gdbus`, `xdotool`, and Python 3 with the bindings for AT-SPI.
- `App` waits for what a person waits for, clicks only what stands still, and records every click with its position.
- `Element` is what the app tells a screen reader: a role, a label, a value, and a place. **What has no accessible name cannot
  be found**, so a journey also shows what is missing for people who use a screen reader.
- For a project's own tests, `AppUi` is the interface to replace.

## The library for places

A Flutter app on Linux stops for 25 seconds whenever somebody asks where one of its elements is, because it asks itself over
D-Bus. The small library in [`src/main/native`](src/main/native/atk-place.c) is loaded into the app and answers in its
place. Build it once and pass its path to `RunningApp`:

```sh
gcc -shared -fPIC -O2 -o atk-place.so src/main/native/atk-place.c -ldl -Wl,--unresolved-symbols=ignore-all
```

## Good to know

- A disabled button looks like an enabled one here. Check the effect of a click, never the click.
- A text field loses its label as soon as it has a value.
- A long list shows only the part near the screen. Search in it before you look for a row.
