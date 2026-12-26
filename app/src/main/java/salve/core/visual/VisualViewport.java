package salve.core.visual;

/** Aspect-preserving zoom and pan in view coordinates, shared by vector and image surfaces. */
public final class VisualViewport {
    public static final float MIN_ZOOM = 1f, MAX_ZOOM = 8f;
    private float width, height, fittedWidth, fittedHeight, zoom = 1f, panX, panY;

    public void resize(float width, float height, float contentWidth, float contentHeight) {
        if (!finitePositive(width) || !finitePositive(height) || !finitePositive(contentWidth) || !finitePositive(contentHeight)) {
            this.width = this.height = fittedWidth = fittedHeight = 0f;
            reset();
            return;
        }
        this.width = width; this.height = height;
        float fit = Math.min(width / contentWidth, height / contentHeight);
        fittedWidth = contentWidth * fit;
        fittedHeight = contentHeight * fit;
        clamp();
    }

    /** Keep the content beneath the pinch focal point stationary unless the edge is reached. */
    public void zoomBy(float factor, float x, float y) {
        if (!finitePositive(factor) || !Float.isFinite(x) || !Float.isFinite(y) || width <= 0f) return;
        float next = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * factor));
        float ratio = next / zoom;
        panX = x - width / 2f - (x - width / 2f - panX) * ratio;
        panY = y - height / 2f - (y - height / 2f - panY) * ratio;
        zoom = next;
        clamp();
    }

    public void panBy(float dx, float dy) {
        if (Float.isFinite(dx) && Float.isFinite(dy)) {
            panX += dx; panY += dy; clamp();
        }
    }

    public void reset() { zoom = MIN_ZOOM; panX = panY = 0f; }

    public float zoom() { return zoom; }
    public float centerX() { return width / 2f + panX; }
    public float centerY() { return height / 2f + panY; }
    public float contentWidth() { return fittedWidth * zoom; }
    public float contentHeight() { return fittedHeight * zoom; }
    public float left() { return centerX() - contentWidth() / 2f; }
    public float top() { return centerY() - contentHeight() / 2f; }
    public float right() { return centerX() + contentWidth() / 2f; }
    public float bottom() { return centerY() + contentHeight() / 2f; }

    private void clamp() {
        float maxX = Math.max(0f, (contentWidth() - width) / 2f);
        float maxY = Math.max(0f, (contentHeight() - height) / 2f);
        panX = Math.max(-maxX, Math.min(maxX, panX));
        panY = Math.max(-maxY, Math.min(maxY, panY));
    }
    private static boolean finitePositive(float value) { return Float.isFinite(value) && value > 0f; }
}
