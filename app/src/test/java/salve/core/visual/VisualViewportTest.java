package salve.core.visual;

import org.junit.Test;
import static org.junit.Assert.*;

public class VisualViewportTest {
    @Test public void fitsWithoutDistortion() {
        VisualViewport view = new VisualViewport();
        view.resize(600, 900, 1000, 500);
        assertEquals(600f, view.contentWidth(), .01f);
        assertEquals(300f, view.contentHeight(), .01f);
        assertEquals(300f, view.top(), .01f);
        view.panBy(900, -900);
        assertEquals(0f, view.left(), .01f);
        assertEquals(300f, view.top(), .01f);
    }

    @Test public void pinchKeepsFocalPointAndResetRestoresFit() {
        VisualViewport v = new VisualViewport();
        v.resize(600, 600, 1000, 1000);
        v.zoomBy(2, 200, 400);
        assertEquals(-200f, v.left(), .01f);
        assertEquals(-400f, v.top(), .01f);
        v.reset();
        assertEquals(0f, v.left(), .01f);
        assertEquals(0f, v.top(), .01f);
        assertEquals(1f, v.zoom(), .01f);
    }

    @Test public void panCannotLoseDrawingAndZoomIsBounded() {
        VisualViewport v = new VisualViewport();
        v.resize(600, 500, 600, 500);
        v.zoomBy(1000f, 300, 250);
        assertEquals(8f, v.zoom(), .01f);
        v.panBy(100000f, -100000f);
        assertEquals(0f, v.left(), .01f);
        assertEquals(500f, v.bottom(), .01f);
        v.zoomBy(.00001f, 300, 250);
        assertEquals(1f, v.zoom(), .01f);
        assertEquals(0f, v.left(), .01f);
        assertEquals(0f, v.top(), .01f);
    }

    @Test public void handlesResizeAndInvalidInput() {
        VisualViewport v = new VisualViewport();
        v.resize(600, 600, 1000, 1000);
        v.zoomBy(4, 300, 300);
        v.panBy(Float.NaN, 5);
        v.zoomBy(Float.NaN, 300, 300);
        assertEquals(4f, v.zoom(), .01f);
        v.resize(900, 500, 1000, 500);
        assertEquals(2f, v.contentWidth()/v.contentHeight(), .001f);
        v.resize(0, 0, 0, 0);
        assertEquals(1f, v.zoom(), .01f);
        assertEquals(0f, v.contentWidth(), .01f);
    }
}
