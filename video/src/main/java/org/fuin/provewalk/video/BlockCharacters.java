package org.fuin.provewalk.video;

import java.awt.Graphics2D;

/** Characters that fill their cell to its edge, so that neighbors touch. Fonts leave gaps between them. */
final class BlockCharacters {

    /** Which quarters the characters from U+2596 to U+259F fill: 1 left upper, 2 right upper, 4 left lower, 8 right lower. */
    private static final int[] QUARTERS = {4, 8, 1, 13, 9, 7, 11, 2, 6, 14};

    private static final char FIRST_QUARTER = '▖';

    private BlockCharacters() {
    }

    /** Draws a character if it is one of these, and says whether it was. */
    static boolean draw(Graphics2D graphics, char character, int x, int y, int width, int height) {
        final int middle = width / 2;
        final int half = height / 2;
        switch (character) {
            case '█' -> graphics.fillRect(x, y, width, height);
            case '▀' -> graphics.fillRect(x, y, width, half);
            case '▄' -> graphics.fillRect(x, y + half, width, height - half);
            case '▌' -> graphics.fillRect(x, y, middle, height);
            case '▐' -> graphics.fillRect(x + middle, y, width - middle, height);
            case '─' -> graphics.fillRect(x, y + half, width, 1);
            case '│' -> graphics.fillRect(x + middle, y, 1, height);
            default -> {
                final int index = character - FIRST_QUARTER;
                if (index < 0 || index >= QUARTERS.length) {
                    return false;
                }
                for (int quarter = 0; quarter < 4; quarter++) {
                    if ((QUARTERS[index] & 1 << quarter) != 0) {
                        final boolean right = quarter % 2 == 1;
                        final boolean lower = quarter > 1;
                        graphics.fillRect(right ? x + middle : x, lower ? y + half : y,
                                right ? width - middle : middle, lower ? height - half : half);
                    }
                }
            }
        }
        return true;
    }
}
