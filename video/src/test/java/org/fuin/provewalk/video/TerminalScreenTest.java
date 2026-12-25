package org.fuin.provewalk.video;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class TerminalScreenTest {

    private final TerminalScreen screen = new TerminalScreen(20, 4, 400, 200);

    @Test
    void takesCharactersAndControlSequencesInPieces() throws Exception {
        final byte[] data = "\u001b[31mgrün\u001b[0m ─ ▶\u001b]2;title\u0007\r\n\u001b[3Cthere".getBytes(StandardCharsets.UTF_8);
        for (final byte each : data) {
            screen.write(new byte[] {each});
        }

        assertThat(screen.row(0)).as("the first row").isEqualTo("grün ─ ▶");
        assertThat(screen.row(1)).as("the second row, after a moved cursor").isEqualTo("   there");
    }

    @Test
    void comesBackFromAFullScreenProgram() throws Exception {
        screen.write("$ edit\r\n\u001b[?1049h\u001b[H\u001b[2Jfull screen".getBytes(StandardCharsets.UTF_8));
        assertThat(screen.row(0)).as("the program").isEqualTo("full screen");
        screen.write("\u001b[?1049l".getBytes(StandardCharsets.UTF_8));
        assertThat(screen.row(0)).as("what was there before").isEqualTo("$ edit");
    }

    @Test
    void drawsColorsAndStaysWithinItsSize() throws Exception {
        assertThat(screen.width()).as("the width").isLessThanOrEqualTo(404);
        assertThat(screen.height()).as("the height").isLessThanOrEqualTo(204);
        screen.write("\u001b[?25l\u001b[48;2;10;200;30m \u001b[0m\u001b[38;5;196m█".getBytes(StandardCharsets.UTF_8));
        final BufferedImage picture = new BufferedImage(screen.width(), screen.height(), BufferedImage.TYPE_INT_RGB);
        final Graphics2D graphics = Pictures.graphics(picture);
        screen.draw(graphics, 0, 0);
        graphics.dispose();

        final int cell = (screen.width() - 4) / 20;
        assertThat(picture.getRGB(4, 4) & 0xffffff).as("a colored cell").isEqualTo(0x0ac81e);
        assertThat(picture.getRGB(2 + cell + 2, 4) & 0xffffff).as("a colored block").isEqualTo(0xff0000);
        assertThat(Arrays.stream(picture.getRGB(2 + 3 * cell, 0, cell, screen.height(), null, 0, cell)).distinct().count())
                .as("an empty cell has only the ground").isEqualTo(1);
    }
}
