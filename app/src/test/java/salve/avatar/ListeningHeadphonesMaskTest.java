package salve.avatar;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ListeningHeadphonesMaskTest {
    @Test public void onlyExistingTwoEarpieceRegionsRemain() {
        int width = 512, height = 768;
        int original = 0xffb5fbff;
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, original);
        assertTrue(ListeningHeadphonesMask.restrict(pixels, width, height));
        int left = 0, right = 0;
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int side = ListeningHeadphonesMask.side((x + .5f) / width, (y + .5f) / height);
            if (side == 1) left++;
            if (side == 2) right++;
            assertEquals(side == 0 ? 0 : original, pixels[y * width + x]);
        }
        assertTrue(left > 0);
        assertTrue(right > 0);
        assertEquals(0, ListeningHeadphonesMask.side(.50f, .11f)); // face/eyes
        assertEquals(0, ListeningHeadphonesMask.side(.44f, .075f)); // blue hair star
        assertEquals(0, ListeningHeadphonesMask.side(.62f, .40f)); // arm/torso
    }

    @Test public void usesExistingAlphaAndFailsClosedWithoutBothEarpieces() {
        int width = 100, height = 100;
        int[] pixels = new int[width * height];
        pixels[8 * width + 39] = 0x7f123456;
        pixels[8 * width + 61] = 0x00000000;
        pixels[20 * width + 50] = 0xffabcdef;
        assertFalse(ListeningHeadphonesMask.restrict(pixels, width, height));
        assertEquals(0x7f123456, pixels[8 * width + 39]);
        assertEquals(0, pixels[20 * width + 50]);
        pixels[8 * width + 61] = 0x35123456;
        assertTrue(ListeningHeadphonesMask.restrict(pixels, width, height));
        assertEquals(0x35123456, pixels[8 * width + 61]);
        assertFalse(ListeningHeadphonesMask.restrict(new int[0], width, height));
    }
}
