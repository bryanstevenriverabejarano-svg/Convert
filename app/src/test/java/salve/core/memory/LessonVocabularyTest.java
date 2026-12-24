package salve.core.memory;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import salve.data.db.RecuerdoEntity;

public class LessonVocabularyTest {
    private static final String ORIGINAL = "Quiero enseñarte algo. En un idioma que acabo de inventar, «Lume» significa esperanza, «Kaen» significa camino y «Niri» significa recordar. Guárdalo para más adelante";
    private static final String CHANGE = "Me he equivocado. Kaen realmente significa hogar, no camino. Corrige lo que aprendiste.";
    private static RecuerdoEntity row(int id, String phrase, String tag) {
        RecuerdoEntity r = new RecuerdoEntity();
        r.id = id;
        r.timestamp = id;
        r.frase = phrase;
        r.etiquetas = "[\"" + tag + "\"]";
        return r;
    }
    @Test public void revisionAndAttributionSurviveReorderedRows() {
        LessonVocabulary v = new LessonVocabulary();
        v.read(Arrays.asList(row(3,CHANGE,LessonVocabulary.LESSON),
            row(1, ORIGINAL,"declaracion_directa"),row(2,"Aera significa esencia inmaterial",LessonVocabulary.PROPOSAL),
            row(4,"Kaen significa ruta",LessonVocabulary.PROPOSAL)));
        String all = v.answer("¿Recuerdas el idioma que inventamos?");
        assertTrue(all.contains("Lume — esperanza"));
        assertTrue(all.contains("Niri — recordar"));
        assertTrue(all.contains("Aera — esencia inmaterial (la propuse yo"));
        assertTrue(all.contains("Kaen — hogar"));
        assertTrue(all.contains("antes «camino»"));
        assertFalse(all.contains("ruta"));
        assertTrue(v.answer("¿Qué significan Niri, Kaen, Lume y Aera?").contains("recuerdos:3"));
        assertTrue(v.matchesCorrection(CHANGE));
        assertNull(v.answer("¿Qué significa otra?"));
        v.read(Collections.emptyList());
        assertNull(v.answer("¿Recuerdas el idioma que inventamos?"));
    }
    @Test public void noInferredLessonOrOverwrite() {
        LessonVocabulary v = new LessonVocabulary();
        v.read(Arrays.asList(row(1,ORIGINAL,"sintesis_agente"),row(2,CHANGE,"declaracion_directa")));
        assertNull(v.answer("¿Qué significa Kaen?"));
        assertFalse(LessonVocabulary.lesson("No guardes este idioma inventado. Miko significa sol."));
        assertFalse(LessonVocabulary.correction("¿Me equivoqué? Kaen significa camino."));
        assertFalse(LessonVocabulary.requestToCreate("Inventa una palabra para un idioma."));
        assertTrue(LessonVocabulary.requestToCreate("Inventa una palabra para ese idioma y recuérdala."));
        assertEquals("Aera significa la esencia",LessonVocabulary.proposal("He inventado la palabra 'Aera'. Significa la esencia, intangible."));
        assertNull(LessonVocabulary.proposal("Aera significa luz. Niri significa fuego."));
    }
    @Test public void disallowsNegationAndOrphanedProposals() {
        assertFalse(LessonVocabulary.requestToCreate("Inventa una palabra del idioma y no la guardes."));
        assertNull(LessonVocabulary.proposal("No sé si Lume significa luz."));
        LessonVocabulary v = new LessonVocabulary();
        RecuerdoEntity old = row(9,"Solan significa cielo",LessonVocabulary.PROPOSAL);
        old.etiquetas = "[\"vocabulario_propuesto\",\"leccion_1\"]";
        v.read(Arrays.asList(row(7,ORIGINAL,LessonVocabulary.LESSON),old));
        assertNull(v.answer("¿Qué significa Solan?"));
        assertTrue(v.answer("¿Cuál de esas palabras inventaste tú?").contains("No he podido"));
    }
    @Test public void unrelatedLanguageQuestionDoesNotExposeTheLesson() {
        assertFalse(LessonVocabulary.lookup("¿Recuerdas el idioma que hablo?"));
        assertTrue(LessonVocabulary.lookup("¿Recuerdas el idioma que inventamos?"));
    }

    @Test public void proposalUsesOnlyOneNovelDefinition() {
        LessonVocabulary v = new LessonVocabulary();
        v.read(Arrays.asList(row(1, ORIGINAL, LessonVocabulary.LESSON)));
        assertEquals("Zori significa refugio", v.newProposal("Lume significa esperanza. Propongo «Zori», que significa refugio."));
        assertNull(v.newProposal("Kaen significa otra cosa."));
        assertNull(v.newProposal("Zori significa refugio. Sora significa viento."));
        assertNull(v.newProposal("Lume significa esperanza."));
    }
    @Test public void glossRespectsOrderAndDoesNotMaskReasoning() {
        LessonVocabulary v = new LessonVocabulary();
        v.read(Arrays.asList(row(1,ORIGINAL,LessonVocabulary.LESSON),row(3,CHANGE,LessonVocabulary.LESSON)));
        assertTrue(v.gloss("Traduce la frase «Niri Kaen Lume».").contains("recordar · hogar · esperanza"));
        assertNull(v.gloss("Traduce Niri Desconocida"));
        assertNull(v.gloss("Traduce Kaen y explica tu respuesta"));
        String why = "¿Qué significado tuvo Kaen y por qué cambió?";
        assertNull(v.answer(why));
        assertTrue(v.evidence(why).contains("origen recuerdos:1"));
        assertTrue(v.evidence(why).contains("recuerdos:3"));
        assertEquals("",v.evidence("Explica la fotosíntesis"));
        assertEquals("",v.evidence("Olvida Kaen y explica por qué"));
    }

    @Test public void revisionMentioningTheLanguageKeepsItsSiblings() {
        LessonVocabulary v = new LessonVocabulary();
        String revision = "Corrige el idioma que inventamos. Kaen significa refugio. Guarda el cambio.";
        assertFalse(LessonVocabulary.lesson(revision));
        v.read(Arrays.asList(row(1,ORIGINAL,LessonVocabulary.LESSON),row(2,revision,LessonVocabulary.LESSON)));
        assertEquals("leccion_1",v.sourceTag());
        assertTrue(v.gloss("¿Qué significa «Kaen Niri» en nuestro idioma?").contains("refugio · recordar"));
        assertTrue(v.gloss("¿Qué significa «Lume Kaen» utilizando el idioma que te acabo de enseñar?").contains("esperanza · refugio"));
        String compound = "¿Qué significa ahora «Kaen Niri» y qué error cometimos anteriormente?";
        assertNull(v.gloss(compound));
        assertNull(v.answer(compound));
        assertTrue(v.evidence(compound).contains("camino"));
    }
    @Test public void mixedCorrectionsCannotPartiallyRewriteALesson() {
        LessonVocabulary v = new LessonVocabulary();
        String mixed = "Corrige esto. Kaen significa mar y Uren significa ola.";
        v.read(Arrays.asList(row(1,ORIGINAL,LessonVocabulary.LESSON)));
        assertTrue(v.ambiguousCorrection(mixed));
        assertFalse(v.ambiguousCorrection("Corrige mi resumen. Tasa significa porcentaje."));
        assertFalse(v.matchesCorrection(mixed));
        assertFalse(v.matchesCorrection("Corrige esto. Kaen significa casa. Kaen significa nube."));
        assertTrue(v.answer("¿Qué significa Kaen?").contains("camino"));
    }

    @Test public void importedMalformedOrDerivedRowsCannotBecomeUserLessons() {
        LessonVocabulary v = new LessonVocabulary();
        RecuerdoEntity bad = row(1, ORIGINAL, LessonVocabulary.LESSON);
        bad.etiquetas = "{\"value\":\"vocabulario_usuario\"}";
        v.read(Arrays.asList(bad));
        assertNull(v.answer("¿Qué significa Kaen?"));
        bad.etiquetas = "[\"vocabulario_usuario\",\"sintesis_agente\"]";
        v.read(Arrays.asList(bad));
        assertNull(v.answer("¿Qué significa Kaen?"));
        v.read(Arrays.asList(row(1, ORIGINAL, LessonVocabulary.LESSON),
            row(2,"Corrige esto. Kaen significa mar y Uren significa ola.",LessonVocabulary.LESSON)));
        assertTrue(v.answer("¿Qué significa Kaen?").contains("camino"));
        assertFalse(v.answer("¿Qué significa Kaen?").contains("mar"));
    }

}
