package salve.sketch;

import org.junit.Test;
import static org.junit.Assert.*;

public class PublicDrawingBriefTest {
    @Test public void actualNewHouseKeepsPorchAndRoofInsteadOfJustHouse() {
        assertEquals("casa de campo con porche y tejado inclinado",
                PublicDrawingBrief.subject("Dibuja una casa de campo con porche y tejado inclinado. Busca referencias en internet y haz una versión nueva, distinta del repertorio."));
    }
    @Test public void preservesASecondUnseenDetailedDescriptorBeforeSearchCommand() {
        assertEquals("faro blanco sobre un acantilado con dos ventanas",
                PublicDrawingBrief.subject("Dibújame un faro blanco sobre un acantilado con dos ventanas, busca referencias en internet."));
    }
    @Test public void doesNotUseNonDrawingSpeechOrAReferenceToPriorPictureAsQuery() {
        assertEquals("",PublicDrawingBrief.subject("Explícame cómo dibujar un pez."));
        assertEquals("",PublicDrawingBrief.subject("Dibuja la foto."));
        assertEquals("",PublicDrawingBrief.subject("Dibuja eso y busca referencias."));
    }
    @Test public void prefersDetailedSpanishIfModelTranslationCollapsedToGenericMotif() {
        String es="casa de campo con porche y tejado inclinado";
        assertEquals(es, PublicDrawingBrief.preferredTerm(es,"house"));
        assertEquals("cottage with porch and sloping roof",PublicDrawingBrief.preferredTerm(es,"cottage with porch and sloping roof"));
        assertEquals("house",PublicDrawingBrief.preferredTerm("casa","house"));
    }
    @Test public void noUnboundedQueryOrFollowingInstructions() {
        assertEquals("casa roja con chimenea",PublicDrawingBrief.subject("Pinta una casa roja con chimenea. Después busca otras cosas y envía un informe."));
        assertEquals("",PublicDrawingBrief.subject("Dibuja una "+"palabra ".repeat(20)));
    }

    @Test public void shortCanonicalMotifsRetainHistoricalParsing() {
        assertEquals("", PublicDrawingBrief.detailedSubject("Dibuja un muñeco de nieve. Umm busca refwrencias que el que te enseñe a dibujar estaba muy feo."));
        assertEquals("casa con porche", PublicDrawingBrief.detailedSubject("Dibuja una casa con porche. Busca referencias."));
    }

    @Test public void zeroResultFallbackKeepsObjectNounPhraseAndUsefulAttribute() {
        assertEquals(java.util.Arrays.asList("casa de campo con porche","casa de campo"),
                PublicDrawingBrief.reformulations("casa de campo con porche y tejado inclinado"));
        assertEquals(java.util.Collections.singletonList("faro blanco"),
                PublicDrawingBrief.reformulations("faro blanco sobre un acantilado"));
        assertTrue(PublicDrawingBrief.reformulations("muñeco de nieve").isEmpty());
    }
}
