package salve.avatar;

/**
 * Restrict the existing astral circuit mask to the two calibrated earpieces
 * of the current, standing, frontal Salve. Coordinates are normalized to the
 * mask, so the existing 512x768 mask still aligns to its 1024x1536 living mesh.
 * No tint is synthesized outside the existing circuit mask.
 */
final class ListeningHeadphonesMask {
    private ListeningHeadphonesMask() { }

    static int side(float x, float y) {
        if (y < .038f || y >= .14f) return 0;
        if (x >= .35f && x < .425f) return 1;
        if (x >= .575f && x < .65f) return 2;
        return 0;
    }

    /** In-place on a disposable copy of the real mask; fail closed if either disk is absent. */
    static boolean restrict(int[] pixels, int width, int height) {
        if (pixels == null || width <= 0 || height <= 0
                || pixels.length != (long) width * height) return false;
        boolean left = false, right = false;
        for (int y = 0, i = 0; y < height; y++) {
            for (int x = 0; x < width; x++, i++) {
                int side = side((x + .5f) / width, (y + .5f) / height);
                if (side == 0) pixels[i] = 0;
                else if ((pixels[i] >>> 24) > 0) {
                    if (side == 1) left = true; else right = true;
                }
            }
        }
        return left && right;
    }
}
