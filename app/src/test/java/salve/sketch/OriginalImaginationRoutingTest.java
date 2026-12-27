package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class OriginalImaginationRoutingTest {
    private static final String ACTUAL="Me parece una idea genial, Salve. Dibuja una representacion sencilla de esa transicion de un recuerdo sensorial a una idea nueva, usando tu propia imaginacion.";
    private static final String FULL="Dibuja una representacion sencilla de esa transicion de un recuerdo sensorial a una idea nueva, usando tu propia imaginacion.";

    @Test public void actualMeaningQuestionDoesNotRequestAnotherDrawing() throws Exception {
        String actual="Nouclau de nuevo, Salve. Me gustaron las formas de tu dibujo concepto de salve. Que representan para ti los anillos y las conexiones que dibujaste?";
        assertEquals(SketchTalk.Kind.MEANING,SketchTalk.parse(actual));
        assertEquals(SketchRequest.Kind.NONE,SketchRequest.parse(actual,SketchTestAssets.library()).kind);
        assertEquals(SketchRequest.FollowUp.NONE,SketchRequest.followUp(actual));
        assertEquals("",OriginalSketchRequest.brief(actual));
        for (String question:new String[]{"Explícame de nuevo el significado de los colores del dibujo.", "¿Qué simbolizan los trazos de la versión anterior?", "¿Qué querías expresar con esas líneas? Dame más detalle."}) {
            assertTrue(question,SketchTalk.interpretationQuestion(question));
            assertEquals(question,SketchRequest.Kind.NONE,SketchRequest.parse(question,SketchTestAssets.library()).kind);
            assertEquals(question,SketchRequest.FollowUp.NONE,SketchRequest.followUp(question));
        }
    }

    @Test public void realDrawingOrdersAndOtherQuestionsKeepTheirRoutes() throws Exception {
        assertFalse(SketchTalk.interpretationQuestion("Dibuja una figura que represente la amistad."));
        assertFalse(SketchTalk.interpretationQuestion("¿Qué significan los anillos? Dibújalos de nuevo."));
        assertFalse(SketchTalk.interpretationQuestion("Explica qué representan las líneas y dibuja otra versión."));
        assertFalse(SketchTalk.interpretationQuestion("Qué significa democracia?"));
        assertEquals(SketchRequest.FollowUp.IMPROVE,SketchRequest.followUp("Inténtalo de nuevo"));
        assertEquals(SketchRequest.Kind.AGAIN,SketchRequest.parse("Mejóralo",SketchTestAssets.library()).kind);
    }

    @Test public void actualMetaphorUsesLocalOriginalCompositionAndKeepsCompleteTarget(){
        String brief=OriginalSketchRequest.brief(ACTUAL);
        assertEquals(FULL,brief);
        assertTrue(ObservedSketchIntent.forbidsSearch(ACTUAL));
        assertTrue(OriginalSketchRequest.prompt(brief,"").contains("transicion de un recuerdo sensorial a una idea nueva"));
        assertTrue(OriginalSketchRequest.reviewPrompt(brief).contains("transicion de un recuerdo sensorial a una idea nueva"));
        assertFalse(brief.contains("Salve"));
        // No prewritten symbolic solution or reference search is selected by this detector.
        assertFalse(SelfPortraitRequest.of(ACTUAL,"representacion sencilla transicion recuerdo").any());
    }

    @Test public void otherExplicitImaginationRequestsKeepTheirOwnSubjects(){
        for(String brief:new String[]{
                "Dibuja una metáfora visual de la incertidumbre usando tu propia imaginación.",
                "Ilustra cómo una semilla se convierte en bosque con tu imaginación.",
                "Dibuja una ciudad sobre las nubes a partir de tu propia imaginación.",
                "Dibuja una idea visual de una amistad usando tu propia imaginación sin usar referencias."}){
            assertEquals(brief,OriginalSketchRequest.brief(brief));
            assertTrue(brief,ObservedSketchIntent.forbidsSearch(brief));
        }
    }

    @Test public void explicitReferencesStillWinOverImaginativeStyle() throws Exception {
        String both="Dibuja una escena de una ciudad usando tu propia imaginación y busca referencias en internet.";
        assertEquals("",OriginalSketchRequest.brief(both));
        assertFalse(ObservedSketchIntent.forbidsSearch(both));
        assertTrue(SketchRequest.parse(both,SketchTestAssets.library()).references);
        String combined="Dibuja una escena usando tu propia imaginación y referencias de internet.";
        assertEquals("",OriginalSketchRequest.brief(combined));
        assertFalse(ObservedSketchIntent.forbidsSearch(combined));
        String photo="Dibuja una escena de la foto usando tu propia imaginación.";
        assertEquals("",OriginalSketchRequest.brief(photo));
        assertEquals("",OriginalSketchRequest.brief("Dibuja una escena con referencias de internet."));
    }

    @Test public void revisionPortraitAndNormalRepertoireRemainSeparate() throws Exception {
        String variation="Dibuja otra versión de la casa usando tu propia imaginación.";
        assertEquals("",OriginalSketchRequest.brief(variation));
        assertTrue(ObservedSketchIntent.forbidsSearch(variation));
        assertEquals("",OriginalSketchRequest.brief("Dibuja otra versión de la casa."));
        assertFalse(ObservedSketchIntent.forbidsSearch("Dibuja otra versión de la casa."));
        String portrait="Dibuja tu rostro usando tu propia imaginación.";
        assertEquals("",OriginalSketchRequest.brief(portrait));
        assertTrue(SelfPortraitRequest.of(portrait,"").salve);
        SketchRequest cat=SketchRequest.parse("Salve, dibuja un gato.",SketchTestAssets.library());
        assertEquals(SketchRequest.Kind.DRAW,cat.kind);assertFalse(cat.scene.isSelfPortrait());
        assertEquals("",OriginalSketchRequest.brief("Salve, dibuja un gato."));
    }

    @Test public void literalAssistantNameRetainedButVocativesDoNotBecomeSearchTerms() throws Exception {
        assertEquals("Dibuja el texto «Hola, Salve, amiga»",DrawingRequestText.command("Dibuja el texto «Hola, Salve, amiga»"));
        assertEquals("Dibuja a Salve, por favor.",DrawingRequestText.command("Dibuja a Salve, por favor."));
        assertEquals("Dibuja una montaña.",DrawingRequestText.command("Dibuja, Salve, una montaña."));
        assertEquals("Dibuja una montaña.",DrawingRequestText.command("Salve Dibuja una montaña."));
        assertEquals("Dibuja una montaña.",DrawingRequestText.command("Dibuja Salve, una montaña."));
        assertEquals("Salve Regina",PublicDrawingBrief.subject("Dibuja Salve Regina."));
        SketchRequest literal=SketchRequest.parse("Dibuja Salve Regina.",SketchTestAssets.library());
        assertEquals(SketchRequest.Kind.UNKNOWN,literal.kind);
        assertEquals("salve regina",literal.unknown);
        assertEquals("casa de campo con porche",PublicDrawingBrief.subject(
                "Me parece una idea genial, Salve. Dibuja una casa de campo con porche. Busca referencias."));
        assertFalse(DrawingRequestText.preservesExplicitName("representacion sencilla transicion recuerdo","Salve Regina"));
        assertTrue(DrawingRequestText.preservesExplicitName("salve regina","Salve Regina"));
        assertTrue(DrawingRequestText.preservesExplicitName("montaña","mountain"));
    }

    @Test public void quotedOrDifferentEarlierTasksDoNotBecomeLocalOriginalDrawings(){
        assertEquals("",OriginalSketchRequest.brief("Cuéntame un cuento. Dibuja una escena usando tu propia imaginación."));
        assertEquals("",OriginalSketchRequest.brief("Dibuja un cartel que diga «usando tu propia imaginación»."));
        assertFalse(ObservedSketchIntent.forbidsSearch("Dibuja un cartel que diga «usando tu propia imaginación»."));
        assertEquals("",OriginalSketchRequest.brief("No dibujes una escena usando tu propia imaginación."));
        assertFalse(ObservedSketchIntent.forbidsSearch("No dibujes una escena usando tu propia imaginación."));
        assertFalse(ObservedSketchIntent.forbidsSearch("Consulta qué es la imaginación."));
    }
}
