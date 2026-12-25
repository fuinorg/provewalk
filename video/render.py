#!/usr/bin/env python3
"""Draws a narrated video from the recording of a presentation.

    render.py <recording>.out <recording>.timing <explanations.yaml> <language> <voice id> <speech folder> <video.mp4>

The recording comes from the system program script. The marks of Provewalk in it say where each step begins and when the
viewer waits. If they say that the viewer turns to another screen, its recording <recording>.mkv is shown until they turn
back to the terminal, with a circle where the person clicks. Waiting is shortened and shown as skipped, and a picture stays until its speech has ended. Needs a
display, such as the one of xvfb-run. RENDER_PICTURES=<folder> also writes one picture per explanation.
"""
import os
import pathlib
import re
import subprocess
import sys

import cairo
import gi
import yaml

gi.require_version("Gdk", "3.0")
gi.require_version("Gtk", "3.0")
gi.require_version("Vte", "2.91")
gi.require_version("PangoCairo", "1.0")
from gi.repository import Gdk, Gtk, Pango, PangoCairo, Vte  # noqa: E402

from speak import pronunciation, speech_file, spoken, told  # noqa: E402

FPS = 25
WIDTH, HEIGHT = 1920, 1080
COLUMNS, ROWS = 110, 30
MARGIN = 28
TITLE_BAR = 44
BUBBLE_TOP, BUBBLE = 12, 64
# Players show subtitles at the bottom, so nothing else is there.
SUBTITLES = 120
BEFORE_SPEECH = 0.4
AFTER_SPEECH = 0.9
LONGEST_PAUSE = 1.5
SCREEN_TOP, SCREEN_HEIGHT = 60, 900
CLICK = 0.6
SHORTEST_WAIT = 5.0
# Stands only in the metadata, so that the explanation has the whole width.
VOICE = {"de": "Die Stimme ist KI-generiert", "en": "The voice is AI-generated"}
SKIPPED = {"de": "Vorgespult", "en": "Skipping ahead"}

MARK = re.compile(rb"\x1b\]7391;provewalk ([^\x07]*)\x07")
UNFINISHED = re.compile(rb"\x1b(?:\[[0-?]*[ -/]*|[\]P_^X][^\x07\x1b]*\x1b?|[ -/]*)?$")
PALETTE = ["#2b2f3a", "#ef6b73", "#8fce7e", "#f0c674", "#6cb2f7", "#c792ea", "#5fd3d0", "#d5d8df",
           "#6b7280", "#ff8790", "#a9e39a", "#ffd98a", "#8fc7ff", "#dcb0ff", "#86e8e5", "#ffffff"]


def color(text):
    rgba = Gdk.RGBA()
    rgba.parse(text)
    return rgba


def read_recording(out, timing):
    """Returns (time, kind, value) with the kinds data and mark."""
    data = pathlib.Path(out).read_bytes().split(b"\n", 1)[1]
    now, offset, chunks = 0.0, 0, []
    for line in open(timing, encoding="ascii"):
        delay, length = line.split()
        now += float(delay)
        chunks.append((offset, now))
        offset += int(length)
    data = data[:offset]
    marks = [(m.start(), m.end(), m[1].decode()) for m in MARK.finditer(data)]
    items = []
    for i, (start, time) in enumerate(chunks):
        end = chunks[i + 1][0] if i + 1 < len(chunks) else offset
        position = start
        for m_start, m_end, name in marks:
            if m_end <= start or m_start >= end:
                continue
            if m_start > position:
                items.append((time, "data", data[position:m_start]))
            if m_start >= start:
                items.append((time, "mark", name))
            position = max(position, min(m_end, end))
        if position < end:
            items.append((time, "data", data[position:end]))
    return items


class Span:
    """A part of a step in which the viewer either watches or waits."""

    def __init__(self, waiting, begin, screen):
        self.waiting, self.begin, self.end, self.screen = waiting, begin, begin, screen
        self.data, self.clicks = [], []

    def length(self):
        return self.end - self.begin


def split(items):
    """Returns what is written before the first step, the spans of each step, and the clock at the time zero."""
    before, steps, current, screen, clock = [], [], None, False, None
    for time, kind, value in items:
        if current is not None:
            current.end = time
        if kind == "data":
            (before if current is None else current.data).append((time, value))
        elif value == "end":
            return before, steps, clock
        elif value.startswith("clock "):
            clock = int(value[6:]) / 1000 - time
        elif value.startswith("click "):
            current.clicks.append((time, tuple(int(part) for part in value[6:].split())))
        elif value in ("screen", "terminal"):
            if screen != (value == "screen"):
                screen = value == "screen"
                current = Span(current.waiting, time, screen)
                steps[-1].append(current)
        elif value.startswith("step "):
            if int(value[5:]) != len(steps) + 1:
                sys.exit(f"Step {value[5:]} follows step {len(steps)}")
            current = Span(False, time, screen)
            steps.append([current])
        elif current is not None and current.waiting != (value == "waiting"):
            current = Span(value == "waiting", time, screen)
            steps[-1].append(current)
    sys.exit("The recording has no end")


def shorten_pauses(span):
    """Moves what is written after a long pause forward."""
    saved, last, data = 0.0, span.begin, []
    for time, value in span.data + [(span.end, None)]:
        saved += max(0.0, time - last - LONGEST_PAUSE)
        last = time
        if value is not None:
            data.append((time - saved, value))
    span.data, span.end = data, span.end - saved


def plan(before, steps, speeches, typing):
    """Returns what is written when, the steps with their beginning, the skipped parts, the parts of the other screen,
    when the viewer returns from it, the clicks in it, and the length."""
    writes, starts, skipped, now = [(0.0, value) for _, value in before], [], [], 1.0
    parts, returns, clicks, away = [], [], [], False
    for spans, speech, fastest in zip(steps, speeches, typing):
        starts.append(now)
        begin = now
        need = BEFORE_SPEECH + speech + AFTER_SPEECH if speech else 0.0
        for span in spans:
            # Whether the other screen stands still cannot be seen from what is written.
            if not span.waiting and not span.screen:
                shorten_pauses(span)
        waits = [span for span in spans if span.waiting]
        watching = sum(span.length() for span in spans if not span.waiting)
        shortest = {id(span): min(span.length(), SHORTEST_WAIT) for span in waits}
        typed = 1.0
        if watching > 0:
            typed = min(1.0, max(1 / fastest, (need - sum(shortest.values())) / watching))
        spare = max(0.0, need - watching * typed - sum(shortest.values()))
        left = sum(span.length() - shortest[id(span)] for span in waits)
        for span in spans:
            length = span.length() * (1.0 if span.waiting else typed)
            if span.waiting and left > 0:
                length = shortest[id(span)] + min(1.0, spare / left) * (length - shortest[id(span)])
            factor = length / span.length() if span.length() else 1.0
            writes += [(now + (time - span.begin) * factor, value) for time, value in span.data]
            if away and not span.screen:
                returns.append(now)
            away = span.screen
            if span.screen:
                parts.append((now, now + length, span.begin, span.end))
                clicks += [(now + (time - span.begin) * factor, point) for time, point in span.clicks]
            if span.waiting and factor < 0.7:
                skipped.append((now, now + length, 1 / factor))
            now += length
        now = max(now, begin + need)
    return writes, starts, skipped, parts, returns, clicks, now + 1.5


class Screen:
    """The terminal, drawn without a window."""

    def __init__(self):
        self.terminal = Vte.Terminal()
        self.terminal.set_size(COLUMNS, ROWS)
        self.terminal.set_scrollback_lines(0)
        self.terminal.set_cursor_blink_mode(Vte.CursorBlinkMode.OFF)
        self.terminal.set_colors(color("#d5d8df"), color("#171a21"), [color(c) for c in PALETTE])
        for size in range(30, 8, -1):
            font = Pango.FontDescription("DejaVu Sans Mono")
            font.set_absolute_size(size * Pango.SCALE)
            self.terminal.set_font(font)
            self.width = self.terminal.get_char_width() * COLUMNS
            self.height = self.terminal.get_char_height() * ROWS
            if (self.width <= WIDTH - 2 * MARGIN - 24
                    and self.height <= HEIGHT - 2 * BUBBLE_TOP - BUBBLE - TITLE_BAR - SUBTITLES - 24):
                break
        self.window = Gtk.OffscreenWindow()
        # The terminal has a small border of its own.
        self.width, self.height = self.width + 4, self.height + 4
        self.terminal.set_size_request(self.width, self.height)
        self.window.add(self.terminal)
        self.window.show_all()
        self.written, self.kept = 0, b""
        self.terminal.connect("window-title-changed", self.titled)
        self.expected = self.seen = None
        self.settle()
        size = self.terminal.get_column_count(), self.terminal.get_row_count()
        if size != (COLUMNS, ROWS):
            sys.exit(f"The terminal has {size[0]} columns and {size[1]} rows")

    def titled(self, terminal):
        self.seen = terminal.get_property("window-title")

    def settle(self):
        """Waits until the terminal has taken in everything: it then has the title that was sent last."""
        self.written += 1
        self.expected = f"rendered-{self.written}"
        self.terminal.feed(f"\x1b]2;{self.expected}\x07".encode())
        for _ in range(100000):
            Gtk.main_iteration_do(True)
            if self.seen == self.expected:
                break
        else:
            sys.exit("The terminal does not answer")
        while Gtk.events_pending():
            Gtk.main_iteration()

    def write(self, data):
        data = self.kept + data
        unfinished = UNFINISHED.search(data)
        end = unfinished.start() if unfinished else len(data)
        try:
            data[:end].decode()
        except UnicodeDecodeError as ex:
            if ex.reason == "unexpected end of data":
                end = ex.start
        self.kept = data[end:]
        if end:
            self.terminal.feed(data[:end])
            self.settle()

    def picture(self):
        surface = cairo.ImageSurface(cairo.FORMAT_ARGB32, self.width, self.height)
        self.terminal.draw(cairo.Context(surface))
        return surface


class OtherScreen:
    """The recording of another screen, read from its beginning to its end."""

    def __init__(self, file, clock):
        if clock is None:
            sys.exit("The recording does not say what time it was")
        self.begin = float(probe(file, "format=start_time")) - clock
        self.size = WIDTH * SCREEN_HEIGHT * 4
        self.decoder = subprocess.Popen(["ffmpeg", "-v", "error", "-i", str(file), "-vf", f"fps={FPS}", "-f", "rawvideo",
                                         "-pix_fmt", "bgra", "-"], stdout=subprocess.PIPE)
        self.number, self.data, self.surface = -1, b"", None

    def show(self, time):
        """Turns to the picture of a time of the recording. Returns whether it is another one."""
        wanted, before = max(0, round((time - self.begin) * FPS)), self.number
        while self.number < wanted:
            data = self.decoder.stdout.read(self.size)
            if len(data) < self.size:
                break
            self.number, self.data = self.number + 1, data
        if self.number < 0:
            sys.exit("The recording of the other screen is empty")
        if self.number != before:
            self.surface = cairo.ImageSurface.create_for_data(bytearray(self.data), cairo.FORMAT_RGB24, WIDTH, SCREEN_HEIGHT)
        return self.number != before

    def close(self):
        # The rest of the recording is not for the viewer.
        self.decoder.kill()
        self.decoder.wait()


def rounded(context, x, y, width, height, radius):
    context.new_sub_path()
    for cx, cy, angle in ((x + width - radius, y + radius, -90), (x + width - radius, y + height - radius, 0),
                          (x + radius, y + height - radius, 90), (x + radius, y + radius, 180)):
        context.arc(cx, cy, radius, angle * 3.14159265 / 180, (angle + 90) * 3.14159265 / 180)
    context.close_path()


def write_text(context, text, font, x, y, rgb, align=0.0):
    """Writes a line whose middle is at y."""
    layout = PangoCairo.create_layout(context)
    layout.set_font_description(Pango.FontDescription(font))
    layout.set_text(text, -1)
    width, height = layout.get_pixel_size()
    context.move_to(x - width * align, y - height / 2)
    context.set_source_rgba(*rgb)
    PangoCairo.show_layout(context, layout)
    return width


def draw(context, screen, title, bubble, alpha, number, count, skipped):
    context.set_source_rgb(0.055, 0.075, 0.11)
    context.paint()
    width, height = screen.width + 24, screen.height + TITLE_BAR + 20
    x, y = (WIDTH - width) / 2, 2 * BUBBLE_TOP + BUBBLE
    context.save()
    rounded(context, x, y, width, height, 14)
    context.clip()
    context.set_source_rgb(0x17 / 255, 0x1a / 255, 0x21 / 255)
    context.paint()
    context.set_source_rgb(0.16, 0.18, 0.23)
    context.rectangle(x, y, width, TITLE_BAR)
    context.fill()
    for i, rgb in enumerate(((0.93, 0.42, 0.38), (0.96, 0.75, 0.31), (0.38, 0.77, 0.33))):
        context.set_source_rgb(*rgb)
        context.arc(x + 26 + i * 24, y + TITLE_BAR / 2, 7, 0, 6.2832)
        context.fill()
    write_text(context, title, "Ubuntu Sans 14", WIDTH / 2, y + TITLE_BAR / 2, (0.78, 0.81, 0.87, 1), 0.5)
    context.set_source_surface(screen.picture(), x + 12, y + TITLE_BAR + 10)
    context.paint()
    context.restore()
    if skipped:
        draw_skipped(context, skipped, x + width - 300, y + TITLE_BAR + 16)
    if bubble:
        draw_bubble(context, bubble, alpha, number, count, x, BUBBLE_TOP, width, BUBBLE)


def draw_skipped(context, skipped, x, y):
    rounded(context, x, y, 280, 48, 24)
    context.set_source_rgba(0.98, 0.70, 0.22, 0.95)
    context.fill()
    write_text(context, f"▶▶  {skipped[0]}  {skipped[1]:.0f}×", "Ubuntu Sans Bold 14", x + 140, y + 24,
               (0.1, 0.08, 0.02, 1), 0.5)


def draw_bubble(context, bubble, alpha, number, count, x, y, width, height):
    rounded(context, x, y, width, height, 16)
    context.set_source_rgba(0.15, 0.39, 0.78, alpha)
    context.fill()
    write_text(context, bubble, "Ubuntu Sans Bold 24", x + width / 2, y + height / 2, (1, 1, 1, alpha), 0.5)
    write_text(context, f"{number} / {count}", "Ubuntu Sans 15", x + width - 28, y + height / 2,
               (0.85, 0.91, 1, alpha), 1.0)


def draw_other(context, picture, clicks, bubble, alpha, number, count, skipped):
    """Draws the other screen in its own size, with the explanation above it."""
    context.set_source_rgb(0.055, 0.075, 0.11)
    context.paint()
    context.set_source_surface(picture, 0, SCREEN_TOP)
    context.paint()
    for age, (x, y) in clicks:
        context.set_source_rgba(1.0, 0.76, 0.2, 1 - age)
        context.set_line_width(5)
        context.new_path()
        context.arc(x, SCREEN_TOP + y, 12 + 26 * age, 0, 6.2832)
        context.stroke()
    if skipped:
        draw_skipped(context, skipped, WIDTH - 340, SCREEN_TOP + 60)
    if bubble:
        draw_bubble(context, bubble, alpha, number, count, MARGIN, 5, WIDTH - 2 * MARGIN, SCREEN_TOP - 10)


def probe(file, entry):
    return subprocess.run(["ffprobe", "-v", "error", "-show_entries", entry, "-of", "csv=p=0", str(file)],
                          check=True, capture_output=True, text=True).stdout


def duration(file):
    return float(probe(file, "format=duration"))


def stamp(seconds):
    millis = round(seconds * 1000)
    return f"{millis // 3600000:02}:{millis // 60000 % 60:02}:{millis // 1000 % 60:02},{millis % 1000:03}"


def subtitles(starts, texts, speeches):
    """One subtitle per sentence. Its time follows from its share of the text."""
    lines = []
    for start, text, speech in zip(starts, texts, speeches):
        now = start + BEFORE_SPEECH
        for sentence in re.split(r"(?<=[.!?])\s+", text):
            length = speech * len(sentence) / max(1, len(re.sub(r"(?<=[.!?])\s+", "", text)))
            lines.append(f"{len(lines) + 1}\n{stamp(now)} --> {stamp(now + length)}\n{sentence}\n")
            now += length
    return "\n".join(lines)


def main():
    out, timing, explanations, language, voice, speech_folder, video = sys.argv[1:]
    content = yaml.safe_load(open(explanations, encoding="utf-8"))
    explained = told(content)
    count = len(content["steps"])
    before, steps, clock = split(read_recording(out, timing))
    if len(steps) != count:
        sys.exit(f"The recording has {len(steps)} steps, but {count} are explained")
    typing = [1.0 if early else float(content["steps"][number - 1].get("typing", 1)) for number, early, _, _ in explained]
    # Nothing is written while the picture before a step is explained.
    steps = [[] if early else steps[number - 1] for number, early, _, _ in explained]
    texts = [text for _, _, _, text in explained]
    words = pronunciation(explanations, language)
    files = [speech_file(speech_folder, spoken(text, words), language, voice) for text in texts]
    speeches = [duration(file) for file in files]
    writes, starts, skipped, parts, returns, clicks, length = plan(before, steps, speeches, typing)

    video = pathlib.Path(video)
    captions = video.with_suffix(".srt")
    captions.write_text(subtitles(starts, texts, speeches), encoding="utf-8")
    chapters = video.with_suffix(".chapters")
    chapters.write_text(";FFMETADATA1\ntitle=" + content["title"] + "\ncomment=" + VOICE[language] + "\n" + "".join(
        f"[CHAPTER]\nTIMEBASE=1/1000\nSTART={round(start * 1000)}\nEND={round(end * 1000)}\ntitle={bubble}\n"
        for start, end, (_, _, bubble, _) in zip(starts, starts[1:] + [length], explained)), encoding="utf-8")

    command = ["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", f"{WIDTH}x{HEIGHT}",
               "-r", str(FPS), "-i", "-", "-i", str(captions), "-i", str(chapters)]
    for file in files:
        command += ["-i", str(file)]
    delayed = "".join(f"[{i + 3}:a]aformat=sample_rates=48000:channel_layouts=stereo,"
                      f"adelay={round((start + BEFORE_SPEECH) * 1000)}:all=1[a{i}];" for i, start in enumerate(starts))
    mixed = "".join(f"[a{i}]" for i in range(len(files)))
    command += ["-filter_complex", f"{delayed}{mixed}amix=inputs={len(files)}:normalize=0,apad[a]",
                "-map", "0:v", "-map", "[a]", "-map", "1", "-map_metadata", "2", "-map_chapters", "2",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "160k",
                "-c:s", "mov_text", "-metadata:s:s:0", "language=" + {"de": "deu", "en": "eng"}[language],
                "-t", f"{length:.3f}", "-movflags", "+faststart", str(video)]
    encoder = subprocess.Popen(command, stdin=subprocess.PIPE)

    pictures = os.environ.get("RENDER_PICTURES")
    screen = Screen()
    other = OtherScreen(pathlib.Path(out).with_suffix(".mkv"), clock) if parts else None
    surface = cairo.ImageSurface(cairo.FORMAT_RGB24, WIDTH, HEIGHT)
    context = cairo.Context(surface)
    shown, position = None, 0
    for frame in range(round(length * FPS)):
        now = frame / FPS
        fresh = b""
        while position < len(writes) and writes[position][0] <= now:
            fresh += writes[position][1]
            position += 1
        if fresh:
            screen.write(fresh)
        step = sum(start <= now for start in starts) - 1
        number, _, bubble, _ = explained[step] if step >= 0 else (0, False, None, "")
        alpha = min(1.0, (now - starts[step]) / 0.4) if step >= 0 else 0.0
        speed = next(((SKIPPED[language], factor) for begin, end, factor in skipped if begin <= now < end), None)
        part = next((part for part in reversed(parts) if part[0] <= now), None)
        # A picture stays until its speech has ended, but not once the viewer has turned back to the terminal.
        if part and any(part[1] <= time <= now for time in returns):
            part = None
        rings = [((now - time) / CLICK, point) for time, point in clicks if 0 <= now - time < CLICK]
        state = (step, alpha, speed, part is None, rings)
        if part:
            begin, end, source, source_end = part
            passed = min(1.0, (now - begin) / (end - begin)) if end > begin else 1.0
            if other.show(source + passed * (source_end - source)) or state != shown:
                draw_other(context, other.surface, rings, bubble, alpha, number, count, speed)
                surface.flush()
                shown = state
        elif fresh or state != shown:
            draw(context, screen, content["title"], bubble, alpha, number, count, speed)
            surface.flush()
            shown = state
        encoder.stdin.write(surface.get_data())
        if pictures and step >= 0 and now + 1.5 / FPS >= (starts + [length])[step + 1]:
            surface.write_to_png(f"{pictures}/{video.stem}-{step + 1:02}.png")
    if other:
        other.close()
    encoder.stdin.close()
    if encoder.wait():
        sys.exit("ffmpeg failed")
    chapters.unlink()
    print(f"{video}: {length:.0f} s, waiting shortened {len(skipped)} times")


if __name__ == "__main__":
    main()
