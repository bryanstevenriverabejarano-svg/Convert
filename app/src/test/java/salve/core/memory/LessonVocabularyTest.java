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
}
