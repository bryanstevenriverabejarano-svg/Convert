package salve.core.visual;

import org.junit.Test;
import static org.junit.Assert.*;

public class VisualRegionTest {
    @Test public void cropsOriginalCoordinatesWithoutNewPixels() {
        VisualRegion r=VisualRegion.parse("{\"region\":[30,40,50,60]}");
        assertNotNull(r);
        assertArrayEquals(new int[]{280,152,240,96},r.crop(1000,400));
    }
    @Test public void boundsAtEdges() {
        VisualRegion r=VisualRegion.parse("{\"region\":[0,0,20,20]}");
        assertArrayEquals(new int[]{0,0,44,22}, r.crop(200,100));
    }
    @Test public void rejectsUnboundedAmbiguousOrMalformedRegions() {
        for(String text : new String[]{"{\"region\":null}","{\"region\":[0,0,100,100]}","{\"region\":[80,10,20,50]}",
                "{\"region\":[-1,10,20,50]}","{\"region\":[0,0,2,2]}","{\"region\":[0,0,20.5,50]}",
                "{\"region\":[\"0\",0,20,50]}","{\"region\":[0,0,20,50],\" otra\":1}","extra {\"region\":[0,0,20,50]}"})
            assertNull(text,VisualRegion.parse(text));
        assertNull(VisualRegion.parse("{\"region\":[0,0,80,80]}").crop(5000,5000));
    }
    @Test public void recognizesDetailButNotActionOrBiography() {
        assertTrue(VisualRegion.requested("Amplía la esquina de la imagen",false));
        assertTrue(VisualRegion.requested("Mira de cerca el texto pequeño",true));
        assertTrue(VisualRegion.requested("Haz zoom",false));
        assertFalse(VisualRegion.requested("Guarda el detalle de la foto",true));
        assertFalse(VisualRegion.requested("¿Quién es esta persona? Amplía la foto",true));
        assertFalse(VisualRegion.requested("Amplía el informe",false));
    }

    @Test public void explicitCornersGroundCropWithoutGuessingObjectLocation() {
        VisualRegion br=VisualRegion.explicitCorner("Amplia la esquina inferior derecha de la imagen y lee el codigo pequeno.");
        assertNotNull(br);
        assertArrayEquals(new int[]{768,480,832,520},br.crop(1600,1000));
        VisualRegion tl=VisualRegion.explicitCorner("Amplía el cuadrante superior izquierda de la foto.");
        assertArrayEquals(new int[]{0,0,832,520},tl.crop(1600,1000));
        assertNull(VisualRegion.explicitCorner("Amplía la esquina inferior derecha del recuadro"));
        assertNull(VisualRegion.explicitCorner("No amplíes la esquina inferior derecha"));
        assertNull(VisualRegion.explicitCorner("Amplía la esquina superior izquierda y la esquina inferior derecha"));
        assertNull(VisualRegion.explicitCorner("Qué pone a la derecha del círculo"));
    }
}
