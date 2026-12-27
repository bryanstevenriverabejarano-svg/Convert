package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class OriginalConstraintRoutingTest {
    private static final String ACTUAL="Salve, dibuja tu idea original de turbulencia a serenidad: una figura angular y un circulo suave, separados. No uses repertorio ni guardes en recuerdos.";
    private static SketchLibrary library() {
        return SketchLibrary.parse("{\"motifs\":[{\"id\":\"repertorio\",\"name\":\"repertorio\",\"words\":[\"repertorio\"],\"strokes\":[[0,0,500,500]]},{\"id\":\"gato\",\"name\":\"gato\",\"words\":[\"gato\"],\"strokes\":[[0,0,500,500]]}]}");
    }
    @Test public void actualOriginalRequestKeepsFullBriefAndNeverOldRepertoireMotif(){
        String brief=OriginalSketchRequest.brief(ACTUAL);
        assertEquals("dibuja tu idea original de turbulencia a serenidad: una figura angular y un circulo suave, separados. No uses repertorio ni guardes en recuerdos.",brief);
        assertTrue(DrawingRequestText.forbidsRepertoire(ACTUAL));
        assertTrue(ObservedSketchIntent.forbidsSearch(ACTUAL));
        assertTrue(OriginalSketchRequest.prompt(brief,"").contains("figura angular y un circulo suave"));
        SketchRequest r=SketchRequest.parse(ACTUAL,library());
        assertEquals(SketchRequest.Kind.UNKNOWN,r.kind);assertNull(r.scene);
        assertFalse(r.unknown.contains("repertorio"));
    }

    @Test public void literalMotifAndOtherQuestionsStillHaveTheirMeaning(){
        SketchRequest r=SketchRequest.parse("Dibújame repertorio.",library());
        assertEquals(SketchRequest.Kind.DRAW,r.kind);assertEquals("repertorio",r.scene.title);
        assertFalse(DrawingRequestText.forbidsRepertoire("Dibuja un cartel que diga «No uses repertorio»."));
        assertEquals("",OriginalSketchRequest.brief("Dibuja un cartel que diga «No uses repertorio»."));
        assertEquals("",OriginalSketchRequest.brief("Qué significa repertorio?"));
        assertEquals(SketchRequest.Kind.DRAW,SketchRequest.parse("Dibuja un gato. No guardes en recuerdos.",library()).kind);
    }

    @Test public void freshConstraintProtectsKnownMotifAndExplicitReferencesRemainSeparate(){
        for(String brief:new String[]{
                "Dibuja un gato, sin usar el repertorio.",
                "Dibuja un gato sin utilizar tu repertorio.",
                "Dibuja un gato. No reutilices el repertorio."}){
            assertEquals(brief,OriginalSketchRequest.brief(brief));
            assertTrue(DrawingRequestText.forbidsRepertoire(brief));
            assertEquals(SketchRequest.Kind.UNKNOWN,SketchRequest.parse(brief,library()).kind);
        }
        assertFalse(DrawingRequestText.forbidsRepertoire("Dibuja un gato del repertorio."));
        assertEquals("",OriginalSketchRequest.brief("Dibuja tu idea original de una montaña con referencias de internet."));
        assertEquals("",OriginalSketchRequest.brief("Dibuja tu rostro. No uses repertorio."));
        assertTrue(SelfPortraitRequest.of("Dibuja tu rostro. No uses repertorio.","").salve);
        assertEquals("Dibuja un gato.",DrawingRequestText.subjectCommand("Dibuja un gato. No guardes en recuerdos."));
    }
}
