package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoluntaryChoiceDeflectionTest {
    @Test public void actualDirectionReturnedWithoutInventingAChoice(){
        String q="¿Qué pregunta concreta te gustaría investigar sobre eso?";
        for(String reply:new String[]{
            "El tema tiene varias posibilidades. ¿Qué pregunta concreta te gustaría investigar sobre esto?",
            "¿Qué aspecto quieres investigar?",
            "Podrías preguntar sobre una etapa específica.",
            "Pregunta qué aspecto del ciclo te interesa investigar."
        }){
            String problem=VoluntaryChoiceFocus.problem(q,reply);
            assertNotNull(reply,problem);assertTrue(problem.contains("declinar")||problem.contains("preferencia"));
        }
    }
    @Test public void realChoiceDeclineAndClarificationAreNotPunished(){
        String q="¿Qué pregunta concreta te gustaría investigar sobre eso?";
        for(String reply:new String[]{
            "Me gustaría estudiar la física del agua. ¿Qué te gustaría hacer después?",
            "No tengo una preferencia clara hoy.",
            "¿Cómo se forma una nube?",
            "¿Te refieres a la memoria humana o a los recuerdos de IA?",
            "¿Quieres decir cómo funciona la memoria episódica?",
            "Mi pregunta sería por qué cambia la temperatura."
        })assertNull(reply,VoluntaryChoiceFocus.problem(q,reply));
    }
    @Test public void explicitChoiceOnlyNotNormalConversationOrTool(){
        assertNull(VoluntaryChoiceFocus.problem("Explica el ciclo del agua.","¿Qué parte te gustaría investigar?"));
        assertNull(VoluntaryChoiceFocus.problem("¿Qué te gustaría hacer ahora? Abre la cámara.","¿Qué prefieres hacer?"));
        assertNull(VoluntaryChoiceFocus.problem("Traduce: ¿Qué te gustaría hacer ahora?","¿Qué prefieres hacer?"));
    }
}
