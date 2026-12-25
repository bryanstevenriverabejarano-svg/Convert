package salve.core.compute;

import org.junit.Test;
import static org.junit.Assert.*;

public class ConstellationGeometryIntegrityTest {
    @Test public void invalidLayoutHasNoSelectableNodes() {
        assertEquals(0, ConstellationModel.positions(4, Float.NaN, 20, 10).length);
        assertEquals(0, ConstellationModel.positions(4, 20, 20, 0).length);
        assertEquals(0, ConstellationModel.positions(4, 20, 20, -1).length);
        assertEquals(0, ConstellationModel.positions(ComputeRouter.MAX_NODES + 1, 20, 20, 10).length);
        assertEquals(0, ConstellationModel.positions(4, Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE).length);
    }
    @Test public void invalidTouchCannotSelectNode() {
        float[][] points = {{10,10},{20,20}};
        assertEquals(-1, ConstellationModel.hit(points, 1000, 1000, Float.POSITIVE_INFINITY));
        assertEquals(-1, ConstellationModel.hit(points, Float.NaN, 10, 4));
    }
    @Test public void malformedGeometryNeverThrowsOrSelectsAnotherNode() {
        assertEquals(-1, ConstellationModel.hit(null, 10, 10, 4));
        assertEquals(-1, ConstellationModel.hit(new float[][]{{10,10}, null}, 10, 10, 4));
        assertEquals(-1, ConstellationModel.hit(new float[][]{{10,10}, {20}}, 10, 10, 4));
    }
    @Test public void equidistantNodesAreAmbiguous() {
        assertEquals(-1, ConstellationModel.hit(new float[][]{{10,0},{-10,0}}, 0, 0, 20));
    }
    @Test public void validUniqueNearestNodeStillSelected() {
        assertEquals(1, ConstellationModel.hit(new float[][]{{10,0},{-10,0}}, -9, 0, 20));
    }
}
