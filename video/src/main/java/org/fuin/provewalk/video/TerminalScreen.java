package org.fuin.provewalk.video;

import com.jediterm.terminal.ArrayTerminalDataStream;
import com.jediterm.terminal.CursorShape;
import com.jediterm.terminal.TerminalColor;
import com.jediterm.terminal.TerminalDisplay;
import com.jediterm.terminal.TextStyle;
import com.jediterm.terminal.emulator.JediEmulator;
import com.jediterm.terminal.emulator.mouse.MouseFormat;
import com.jediterm.terminal.emulator.mouse.MouseMode;
import com.jediterm.terminal.model.JediTerminal;
import com.jediterm.terminal.model.StyleState;
import com.jediterm.terminal.model.TerminalSelection;
import com.jediterm.terminal.model.TerminalTextBuffer;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.LineMetrics;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** The terminal of the recording, drawn without a window. JediTerm knows what its cells contain, and this class draws them. */
final class TerminalScreen {

    static final Color BACKGROUND = new Color(0x171a21);

    private static final Color FOREGROUND = new Color(0xd5d8df);

    private static final int[] PALETTE = {0x2b2f3a, 0xef6b73, 0x8fce7e, 0xf0c674, 0x6cb2f7, 0xc792ea, 0x5fd3d0, 0xd5d8df,
        0x6b7280, 0xff8790, 0xa9e39a, 0xffd98a, 0x8fc7ff, 0xdcb0ff, 0x86e8e5, 0xffffff};

    /** Parts of a color in the cube of 6 x 6 x 6 colors that follows the palette. */
    private static final int[] CUBE = {0, 95, 135, 175, 215, 255};

    private static final int FIRST_GRAY = 232;

    /** Empty space around the text. */
    private static final int BORDER = 2;

    private static final int LARGEST = 30;

    private static final int SMALLEST = 9;

    /** What stands in the second cell of a wide character. */
    private static final char SECOND_CELL = '\uE000';

    private static final char NO_BREAK_SPACE = '\u00a0';

    /** The beginning of a control sequence whose rest has not arrived yet. */
    private static final Pattern UNFINISHED =
            Pattern.compile("\u001b(?:\\[[0-?]*[ -/]*|[\\]P_^X][^\u0007\u001b]*\u001b?|[ -/]*)?\\z");

    private final TerminalTextBuffer buffer;

    private final JediTerminal terminal;

    private final Display display = new Display();

    private final CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE);

    private byte[] keptBytes = {};

    private String keptText = "";

    private final Font font;

    private final List<Font> others;

    private final int cellWidth;

    private final int cellHeight;

    private final int ascent;

    /** The text is as large as the space allows. */
    TerminalScreen(int columns, int rows, int maxWidth, int maxHeight) {
        final StyleState style = new StyleState();
        buffer = new TerminalTextBuffer(columns, rows, style, 0);
        terminal = new JediTerminal(display, buffer, style);
        final Graphics2D graphics = Pictures.graphics(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB));
        int size = LARGEST;
        while (size > SMALLEST && (width(graphics, size) * columns > maxWidth || height(graphics, size) * rows > maxHeight)) {
            size--;
        }
        font = font(size);
        cellWidth = width(graphics, size);
        cellHeight = height(graphics, size);
        ascent = Math.round(font.getLineMetrics("X", graphics.getFontRenderContext()).getAscent());
        graphics.dispose();
        final int found = size;
        others = Stream.of("Noto Sans Mono", "Noto Sans Symbols 2", "Noto Sans Math", Font.DIALOG)
                .map(name -> new Font(name, Font.PLAIN, found)).toList();
    }

    int width() {
        return cellWidth * buffer.getWidth() + 2 * BORDER;
    }

    int height() {
        return cellHeight * buffer.getHeight() + 2 * BORDER;
    }

    /** What stands in a row, without the empty rest of it. */
    String row(int row) {
        return buffer.getLine(row).getText().replace(String.valueOf(SECOND_CELL), "").replace('\0', ' ').stripTrailing();
    }

    /** Takes what the terminal receives. It may end within a character or a control sequence. */
    void write(byte[] data) throws IOException {
        final String text = keptText + decode(data);
        final Matcher unfinished = UNFINISHED.matcher(text);
        final int end = unfinished.find() ? unfinished.start() : text.length();
        keptText = text.substring(end);
        final JediEmulator emulator =
                new JediEmulator(new ArrayTerminalDataStream(text.substring(0, end).toCharArray()), terminal);
        while (emulator.hasNext()) {
            emulator.next();
        }
    }

    private String decode(byte[] data) {
        final ByteBuffer bytes = ByteBuffer.allocate(keptBytes.length + data.length).put(keptBytes).put(data).flip();
        final CharBuffer text = CharBuffer.allocate(bytes.remaining());
        decoder.reset().decode(bytes, text, false);
        keptBytes = new byte[bytes.remaining()];
        bytes.get(keptBytes);
        return text.flip().toString();
    }

    /** Draws the terminal with its left upper corner at a point. */
    void draw(Graphics2D graphics, int left, int top) {
        graphics.setColor(BACKGROUND);
        graphics.fillRect(left, top, width(), height());
        for (int row = 0; row < buffer.getHeight(); row++) {
            for (int column = 0; column < buffer.getWidth(); column++) {
                drawCell(graphics, column, row, left + BORDER + column * cellWidth, top + BORDER + row * cellHeight);
            }
        }
    }

    private void drawCell(Graphics2D graphics, int column, int row, int x, int y) {
        // Nobody has written to this row yet if it has no style.
        final @Nullable TextStyle written = buffer.getStyleAt(column, row);
        final TextStyle style = written == null ? TextStyle.EMPTY : written;
        final boolean cursor = display.cursorVisible && column == terminal.getCursorX() - 1 && row == terminal.getCursorY() - 1;
        Color text = color(style.getForeground(), FOREGROUND);
        Color ground = color(style.getBackground(), BACKGROUND);
        if (style.hasOption(TextStyle.Option.INVERSE) != cursor) {
            final Color swapped = text;
            text = ground;
            ground = swapped;
        }
        if (style.hasOption(TextStyle.Option.DIM)) {
            text = new Color((text.getRed() * 2 + ground.getRed()) / 3, (text.getGreen() * 2 + ground.getGreen()) / 3,
                    (text.getBlue() * 2 + ground.getBlue()) / 3);
        }
        if (!ground.equals(BACKGROUND)) {
            graphics.setColor(ground);
            graphics.fillRect(x, y, cellWidth, cellHeight);
        }
        graphics.setColor(text);
        if (style.hasOption(TextStyle.Option.UNDERLINED)) {
            graphics.fillRect(x, y + ascent + 2, cellWidth, 1);
        }
        final char first = buffer.getCharAt(column, row);
        if (first <= ' ' || first == NO_BREAK_SPACE || first == SECOND_CELL || Character.isLowSurrogate(first)
                || style.hasOption(TextStyle.Option.HIDDEN)
                || BlockCharacters.draw(graphics, first, x, y, cellWidth, cellHeight)) {
            return;
        }
        final String character = Character.isHighSurrogate(first) && column + 1 < buffer.getWidth()
                ? "" + first + buffer.getCharAt(column + 1, row) : String.valueOf(first);
        final int shape = (style.hasOption(TextStyle.Option.BOLD) ? Font.BOLD : Font.PLAIN)
                | (style.hasOption(TextStyle.Option.ITALIC) ? Font.ITALIC : Font.PLAIN);
        graphics.setFont(fontFor(character).deriveFont(shape));
        graphics.drawString(character, x, y + ascent);
    }

    private Font fontFor(String character) {
        return Stream.concat(Stream.of(font), others.stream())
                .filter(each -> each.canDisplayUpTo(character) < 0).findFirst().orElse(font);
    }

    private static Color color(@Nullable TerminalColor color, Color otherwise) {
        if (color == null) {
            return otherwise;
        }
        if (!color.isIndexed()) {
            return new Color(color.toColor().getRGB());
        }
        final int index = color.getColorIndex();
        if (index < PALETTE.length) {
            return new Color(PALETTE[index]);
        }
        if (index >= FIRST_GRAY) {
            final int gray = 8 + (index - FIRST_GRAY) * 10;
            return new Color(gray, gray, gray);
        }
        final int cube = index - PALETTE.length;
        return new Color(CUBE[cube / 36], CUBE[cube / 6 % 6], CUBE[cube % 6]);
    }

    private static Font font(int size) {
        return Pictures.font("DejaVu Sans Mono", Font.MONOSPACED, Font.PLAIN, size);
    }

    private static int width(Graphics2D graphics, int size) {
        return (int) Math.round(font(size).getStringBounds("X", graphics.getFontRenderContext()).getWidth());
    }

    private static int height(Graphics2D graphics, int size) {
        final LineMetrics metrics = font(size).getLineMetrics("X", graphics.getFontRenderContext());
        return Math.round(metrics.getAscent() + metrics.getDescent());
    }

    /** What a recorded program asks of its window. Only the cursor is seen in the video. */
    private static final class Display implements TerminalDisplay {

        private boolean cursorVisible = true;

        private String title = "";

        @Override
        public void setCursorVisible(boolean visible) {
            cursorVisible = visible;
        }

        @Override
        public String getWindowTitle() {
            return title;
        }

        @Override
        public void setWindowTitle(String title) {
            this.title = title;
        }

        @Override
        public @Nullable TerminalSelection getSelection() {
            return null;
        }

        @Override
        public boolean ambiguousCharsAreDoubleWidth() {
            return false;
        }

        @Override
        public void setCursor(int x, int y) {
            // Asked of the terminal when it is drawn.
        }

        @Override
        public void setCursorShape(@Nullable CursorShape shape) {
            // Always a block, which a viewer sees best.
        }

        @Override
        public void beep() {
            // The video has only the voice.
        }

        @Override
        public void scrollArea(int top, int size, int lines) {
            // Every picture is drawn as a whole.
        }

        @Override
        public void useAlternateScreenBuffer(boolean use) {
            // The buffer knows it.
        }

        @Override
        public void terminalMouseModeSet(MouseMode mode) {
            // Nobody uses a mouse here.
        }

        @Override
        public void setMouseFormat(MouseFormat format) {
            // Nobody uses a mouse here.
        }
    }
}
