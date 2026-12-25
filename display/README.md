# Provewalk Display

A screen of its own for a program with windows, so that it never opens a window on the desktop of the person who runs the
journey. The surfaces for the IDE and for desktop apps are built on it. It depends only on the core.

- `VirtualDisplay` starts `Xvfb` with 1920x900 pixels and the window manager `openbox`, records the screen with `ffmpeg`,
  and takes pictures of it. The size leaves room in a video for the explanation above and the subtitles below.
- `Viewer` says who watches. For a viewer, the screen is recorded, and the person points before they click and leaves time
  to read. A test run records nothing and loses no time.
- `Processes` starts and ends the programs that belong to a display.
