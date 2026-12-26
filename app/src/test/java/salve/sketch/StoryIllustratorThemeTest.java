package salve.sketch;
import org.junit.Test;
import static org.junit.Assert.*;

public class StoryIllustratorThemeTest {
    private static final String REQUEST="Cuentame un cuento breve e ilustrado sobre una mariposa que encuentra un faro y ayuda a un barco perdido. Dibuja tres escenas.";
    private static final String STORY="Una mariposa descansó en una hoja.\n\n"
            +"El sol brilló sobre el mar.\n\n"
            +"El viento agitó las flores.\n\n"
            +"La mariposa descubrió un faro en la niebla.\n\n"
            +"Un barco perdido necesitaba ayuda.\n\n"
            +"Siguió el faro hasta que estuvo a salvo.";
    @Test public void reservesSlotsForTheSubjectsOfTheRequest()throws Exception{
        SketchLibrary library=SketchTestAssets.library();
        String out=StoryIllustrator.annotate(STORY,library,false,3,REQUEST);
        assertEquals(3,SketchProtocol.extract(out,library).scenes.size());
        assertTrue(out.contains("[[salve_draw:mariposa]]"));
        assertTrue(out.contains("[[salve_draw:faro"));
        assertTrue(out.contains("[[salve_draw:barco"));
        assertFalse(out.contains("[[salve_draw:hoja"));
        assertFalse(out.contains("[[salve_draw:sol"));
        assertTrue(out.indexOf("[[salve_draw:barco")>out.indexOf("Un barco perdido"));
        assertEquals(SketchProtocol.extract(STORY,library).clean,SketchProtocol.extract(out,library).clean);
    }
    @Test public void draftDoesNotSpendSlotsOnIncidentalObjectsBeforePlot()throws Exception{
        SketchLibrary library=SketchTestAssets.library();
        String prefix="Una mariposa descansó en una hoja.\n\nEl sol brilló sobre el mar.\n\nEl viento agitó";
        String out=StoryIllustrator.annotate(prefix,library,true,3,REQUEST);
        assertEquals(1,SketchProtocol.extract(out,library).scenes.size());
        assertTrue(out.contains("[[salve_draw:mariposa]]"));
    }
    @Test public void withoutRequestedMotifsFinalScenesSpanBeginningMiddleAndEnd()throws Exception{
        SketchLibrary library=SketchTestAssets.library();
        String text="Un árbol.\n\nUna hoja.\n\nUna flor.\n\nUna montaña.\n\nUn castillo.\n\nUn barco.";
        String out=StoryIllustrator.annotate(text,library,false,3,"Cuenta una historia de tres escenas");
        assertEquals(3,SketchProtocol.extract(out,library).scenes.size());
        assertTrue(out.contains("[[salve_draw:arbol]]"));
        assertTrue(out.contains("[[salve_draw:barco]]"));
        assertEquals(SketchProtocol.extract(text,library).clean,SketchProtocol.extract(out,library).clean);
    }
}
