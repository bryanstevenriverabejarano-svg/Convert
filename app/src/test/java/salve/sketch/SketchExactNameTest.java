package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SketchExactNameTest {
    private static SketchLibrary lib() {
        return SketchLibrary.parse("{\"motifs\":[{\"id\":\"luna\",\"name\":\"la luna\",\"words\":[\"luna\"],\"strokes\":[[0,0,20,20]]},"
                + "{\"id\":\"castillo\",\"name\":\"un castillo\",\"words\":[\"castillo\"],\"strokes\":[[0,0,20,20]]}]}");
    }
    private static SketchLibrary.Motif learned(String id,String name,String source,String... aliases) {
        return new SketchLibrary.Motif(id,name,SketchLibrary.Place.ANY,1f,false,Arrays.asList(aliases),new float[][]{{0,0,20,20}},source);
    }
    @Test public void exactObjectWinsAgainstLongerIncidentalAliasInCompoundScene() {
        SketchLibrary library=lib().withLearned(Collections.singletonList(
                learned("lunaabristeNASA".toLowerCase(java.util.Locale.ROOT),"luna abriste nasa","web","luna abriste nasa","luna")));
        assertEquals("luna",library.find("luna").id);
        assertEquals("lunaabristeNASA".toLowerCase(java.util.Locale.ROOT),library.find("luna abriste nasa").id);
        List<SketchLibrary.Mention> mentions=library.mentions("Dibuja un castillo y una luna",false);
        assertEquals(2,mentions.size());
        assertEquals("castillo",mentions.get(0).motif.id);
        assertEquals("luna",mentions.get(1).motif.id);
    }
    @Test public void exactUserTaughtMotifStillTakesPrecedence() {
        SketchLibrary library=lib().withLearned(Collections.singletonList(
                learned("luna","luna","hand","luna")));
        assertEquals("hand",library.find("luna").source);
    }
    @Test public void longerLearnedMotifRemainsAccessibleAndUsefulAliasIsNotErased() {
        SketchLibrary library=lib().withLearned(Collections.singletonList(
                learned("sillonrojo","un sillón rojo","photo","sillon rojo","sillon")));
        assertEquals("sillonrojo",library.find("sillón").id);
        assertEquals("sillonrojo",library.find("sillón rojo").id);
    }
}
