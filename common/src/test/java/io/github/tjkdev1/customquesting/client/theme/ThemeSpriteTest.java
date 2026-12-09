package io.github.tjkdev1.customquesting.client.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// The quest map draws each icon centred on its shape, so a sprite's own offset shows on every node.
class ThemeSpriteTest {
    private static final String FOLDER = "/assets/customquesting/textures/gui/sprites/theme/";

    private static BufferedImage read(String sprite) throws IOException {
        try (InputStream stream =
                Objects.requireNonNull(ThemeSpriteTest.class.getResourceAsStream(FOLDER + sprite + ".png"))) {
            return ImageIO.read(stream);
        }
    }

    private static boolean isOpaque(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >>> 24 != 0;
    }

    // Twice the centre of the opaque pixels' bounding box, so an exact centre is a whole number.
    private static void assertCentred(BufferedImage image) {
        int left = image.getWidth();
        int top = image.getHeight();
        int right = -1;
        int bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (isOpaque(image, x, y)) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x + 1);
                    bottom = Math.max(bottom, y + 1);
                }
            }
        }
        assertEquals(image.getWidth(), left + right, "horizontal centre");
        assertEquals(image.getHeight(), top + bottom, "vertical centre");
    }

    private static void assertMirroredLeftToRight(BufferedImage image) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                assertEquals(image.getRGB(x, y), image.getRGB(image.getWidth() - 1 - x, y), "pixel " + x + ", " + y);
            }
        }
    }

    private static void assertMirroredTopToBottom(BufferedImage image) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                assertEquals(image.getRGB(x, y), image.getRGB(x, image.getHeight() - 1 - y), "pixel " + x + ", " + y);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"check", "cross", "dots", "exclamation", "lock", "star"})
    void iconIsCentredInItsSprite(String icon) throws IOException {
        BufferedImage image = read("icon/" + icon);

        assertEquals(16, image.getWidth());
        assertEquals(16, image.getHeight());
        assertCentred(image);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cross", "dots", "exclamation", "lock", "star"})
    void symmetricIconIsMirrored(String icon) throws IOException {
        assertMirroredLeftToRight(read("icon/" + icon));
    }

    @ParameterizedTest
    @ValueSource(strings = {"circle", "diamond", "hexagon", "rounded_square", "square", "triangle"})
    void shapeIsWhiteAndCentredSoTheStateColorTintsIt(String shape) throws IOException {
        BufferedImage image = read("shape/" + shape);

        assertEquals(24, image.getWidth());
        assertEquals(24, image.getHeight());
        assertCentred(image);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                assertTrue(
                        !isOpaque(image, x, y) || (image.getRGB(x, y) & 0xFFFFFF) == 0xFFFFFF, "pixel " + x + ", " + y);
            }
        }
    }

    @Test
    void crossIsMirroredTopToBottom() throws IOException {
        assertMirroredTopToBottom(read("icon/cross"));
    }

    @Test
    void hexagonIsMirroredBothWays() throws IOException {
        BufferedImage image = read("shape/hexagon");

        assertMirroredLeftToRight(image);
        assertMirroredTopToBottom(image);
    }
}
