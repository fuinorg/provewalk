package org.fuin.provewalk.video;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** Draws the pictures of a video: the terminal or another screen, the explanation above it, and what is skipped. */
final class Pictures {

    static final int WIDTH = 1920;

    static final int HEIGHT = 1080;

    /** Size of the recording of another screen. */
    static final int OTHER_HEIGHT = 900;

    /** Seconds in which the circle around a click fades. */
    static final double CLICK_SECONDS = 0.6;

    private static final int OTHER_TOP = 60;

    private static final int MARGIN = 28;

    private static final int TITLE_BAR = 44;

    private static final int BUBBLE_TOP = 12;

    private static final int BUBBLE = 64;

    /** Players show subtitles at the bottom, so nothing else is there. */
    private static final int SUBTITLES = 120;

    private static final int SIDE = 12;

    private static final int COLUMNS = 110;

    private static final int ROWS = 30;

    private static final Color BACKGROUND = new Color(0x0e131c);

    private static final Color TITLE_GROUND = new Color(0x292e3b);

    private static final List<Color> BUTTONS = List.of(new Color(0xed6b61), new Color(0xf5bf4f), new Color(0x61c454));

    private static final Font TITLE = text(Font.PLAIN, 19);

    private static final Font SKIPPED = text(Font.BOLD, 19);

    private static final Font EXPLANATION = text(Font.BOLD, 32);

    private static final Font NUMBER = text(Font.PLAIN, 20);

    /**
     * What the viewer is told.
     *
     * @param bubble The explanation, or null before the first one.
     * @param alpha How much of it is already seen, from 0 to 1.
     * @param number What stands at its end, such as {@code 3 / 13}.
     * @param skipped What is said about shortened waiting, or null.
     */
    record Told(@Nullable String bubble, float alpha, String number, @Nullable String skipped) {
    }

    /** A circle around a click. Its age goes from 0 to 1. */
    record Ring(double age, int x, int y) {
    }

    final BufferedImage picture = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);

    final TerminalScreen terminal = new TerminalScreen(COLUMNS, ROWS, WIDTH - 2 * MARGIN - 2 * SIDE,
            HEIGHT - 2 * BUBBLE_TOP - BUBBLE - TITLE_BAR - SUBTITLES - 2 * SIDE);

    private final String title;

    Pictures(String title) {
        this.title = title;
    }

    /** A font, or one of Java's own if this computer does not have it. */
    static Font font(String name, String otherwise, int style, int size) {
        final Font font = new Font(name, style, size);
        return font.getFamily(Locale.ROOT).equals(name) ? font : new Font(otherwise, style, size);
    }

    static Graphics2D graphics(BufferedImage image) {
        final Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return graphics;
    }

    /** Draws the terminal in a window. */
    void drawTerminal(Told told) {
        final Graphics2D graphics = graphics(picture);
        graphics.setColor(BACKGROUND);
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        final int width = terminal.width() + 2 * SIDE;
        final int height = terminal.height() + TITLE_BAR + 20;
        final int x = (WIDTH - width) / 2;
        final int y = 2 * BUBBLE_TOP + BUBBLE;
        final Shape window = new RoundRectangle2D.Double(x, y, width, height, 28, 28);
        graphics.setColor(TerminalScreen.BACKGROUND);
        graphics.fill(window);
        graphics.setClip(window);
        graphics.setColor(TITLE_GROUND);
        graphics.fillRect(x, y, width, TITLE_BAR);
        for (int i = 0; i < BUTTONS.size(); i++) {
            graphics.setColor(BUTTONS.get(i));
            graphics.fill(circle(x + 26 + i * 24, y + TITLE_BAR / 2.0, 7));
        }
        write(graphics, title, TITLE, WIDTH / 2.0, y + TITLE_BAR / 2.0, new Color(0xc7cfde), 0.5);
        terminal.draw(graphics, x + SIDE, y + TITLE_BAR + 10);
        graphics.setClip(null);
        drawSkipped(graphics, told, x + width - 300, y + TITLE_BAR + 16);
        drawBubble(graphics, told, x, BUBBLE_TOP, width, BUBBLE);
        graphics.dispose();
    }

    /** Draws another screen in its own size. */
    void drawOther(BufferedImage screen, List<Ring> rings, Told told) {
        final Graphics2D graphics = graphics(picture);
        graphics.setColor(BACKGROUND);
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        graphics.drawImage(screen, 0, OTHER_TOP, null);
        graphics.setStroke(new BasicStroke(5));
        for (final Ring ring : rings) {
            graphics.setColor(new Color(1f, 0.76f, 0.2f, (float) (1 - ring.age())));
            graphics.draw(circle(ring.x(), OTHER_TOP + ring.y(), 12 + 26 * ring.age()));
        }
        drawSkipped(graphics, told, WIDTH - 340, OTHER_TOP + 60);
        drawBubble(graphics, told, MARGIN, 5, WIDTH - 2 * MARGIN, OTHER_TOP - 10);
        graphics.dispose();
    }

    private static void drawSkipped(Graphics2D graphics, Told told, int x, int y) {
        if (told.skipped() != null) {
            graphics.setColor(new Color(0.98f, 0.70f, 0.22f, 0.95f));
            graphics.fill(new RoundRectangle2D.Double(x, y, 280, 48, 48, 48));
            write(graphics, told.skipped(), SKIPPED, x + 140, y + 24, new Color(0x1a1405), 0.5);
        }
    }

    private static void drawBubble(Graphics2D graphics, Told told, int x, int y, int width, int height) {
        if (told.bubble() != null) {
            graphics.setColor(new Color(0.15f, 0.39f, 0.78f, told.alpha()));
            graphics.fill(new RoundRectangle2D.Double(x, y, width, height, 32, 32));
            final double middle = y + height / 2.0;
            write(graphics, told.bubble(), EXPLANATION, x + width / 2.0, middle, new Color(1, 1, 1, told.alpha()), 0.5);
            write(graphics, told.number(), NUMBER, x + width - 28, middle, new Color(0.85f, 0.91f, 1, told.alpha()), 1);
        }
    }

    /** Writes a line whose middle is at y. The share of its width that lies left of x is 0.5 for centered text. */
    private static void write(Graphics2D graphics, String text, Font font, double x, double y, Color color, double left) {
        graphics.setFont(font);
        graphics.setColor(color);
        final FontMetrics metrics = graphics.getFontMetrics();
        graphics.drawString(text, (float) (x - metrics.stringWidth(text) * left),
                (float) (y + (metrics.getAscent() - metrics.getDescent()) / 2.0));
    }

    private static Shape circle(double x, double y, double radius) {
        return new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius);
    }

    private static Font text(int style, int size) {
        return font("Ubuntu Sans", Font.SANS_SERIF, style, size);
    }
}
