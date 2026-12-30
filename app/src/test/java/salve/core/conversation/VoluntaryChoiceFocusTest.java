package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoluntaryChoiceFocusTest {
    @Test public void capturesOpenChoiceWithoutChoosingForModel(){
        for(String q:new String[]{"Que te gustaria hacer ahora?","¿Qué asunto del mundo te despierta curiosidad hoy?","Que pregunta concreta te gustaria investigar sobre eso?","Salve, ¿qué tema te intriga?","¿Qué pregunta quieres explorar después?"}){
            assertTrue(q,VoluntaryChoiceFocus.invited(q));assertTrue(VoluntaryChoiceFocus.guide(q).contains("propia propuesta"));
            assertTrue(VoluntaryChoiceFocus.guide(q).contains("no tienes una preferencia clara"));
        }
    }
    @Test public void noToolDemandOrExplicitResearchHijack(){
        for(String q:new String[]{"Investiga una pregunta de tu eleccion","Que te gustaria hacer ahora? Abre la camara.","Traduce: que te gustaria hacer ahora","Explica que te gustaria hacer ahora","Que sabes de mi?","Repite que te gustaria hacer ahora","Que tema de mis recuerdos te intriga"}){
            assertFalse(q,VoluntaryChoiceFocus.invited(q));assertEquals("",VoluntaryChoiceFocus.guide(q));
        }
    }
    @Test public void exactEchoIsRepairableButNoForcedAnswer(){
        assertNotNull(VoluntaryChoiceFocus.problem("Que te gustaria hacer ahora?","¿Qué te gustaría hacer ahora?"));
        assertNotNull(VoluntaryChoiceFocus.problem("Que pregunta concreta te gustaria investigar sobre eso?","¿Qué pregunta concreta te gustaría investigar sobre eso?"));
        assertNull(VoluntaryChoiceFocus.problem("Que te gustaria hacer ahora?","Me gustaría dibujar una flor y después preguntarte qué opinas."));
        assertNull(VoluntaryChoiceFocus.problem("Que te gustaria hacer ahora?","Aún no tengo una preferencia clara."));
        assertNull(VoluntaryChoiceFocus.problem("Que te gustaria hacer ahora?","¿Te refieres a investigar o a dibujar?"));
        assertNull(VoluntaryChoiceFocus.problem("Repite: ¿Qué te gustaría hacer ahora?","¿Qué te gustaría hacer ahora?"));
    }
    @Test public void existingReviewerReceivesOnlyARealEchoCorrection(){
        String q="Que te gustaria hacer ahora?";
        assertTrue(TurnChecks.problem(q,"¿Qué te gustaría hacer ahora?",false).contains("copiaste la pregunta actual"));
        String original=TurnChecks.problem(q,"Aún no tengo una preferencia clara.",false);
        assertTrue(original==null||!original.contains("copiaste la pregunta actual"));
    }
}
