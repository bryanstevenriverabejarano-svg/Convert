package salve.core.cognition;

import org.junit.Test;
import static org.junit.Assert.*;

public class UncontrolledComparisonTest {
    @Test public void actualTwoTurnFailureGetsFocused() {
        for(String q:new String[]{
            "Una planta bajo luz azul crecio 8 cm y una bajo luz blanca crecio 5 cm. No controle riego ni semillas. Que observacion es segura y que conclusion no? Dos frases.",
            "Recuerda que no controle el riego ni las semillas. Podria deberse el crecimiento distinto a esas variables? Corrige la conclusion en dos frases."}) {
            assertTrue(q,EpistemicPromptFocus.uncontrolledComparison(q));
            assertTrue(q,EpistemicPromptFocus.relevant(q));
            assertTrue(EpistemicPromptFocus.instruction(q).contains("no jerarquices causas"));
        }
    }
    @Test public void novelDomainsSameMethod() {
        for(String q:new String[]{
            "Dos rutas tuvieron distinto tiempo. No medimos el tráfico. ¿Qué conclusión es segura?",
            "Un grupo vendió más. No se controlaron precios ni horarios. ¿Podría deberse la diferencia a eso?",
            "Dos instrumentos discrepan. Sin comprobar sus condiciones, no se midieron temperaturas. Corrige la conclusión."}) {
            assertTrue(q,EpistemicPromptFocus.uncontrolledComparison(q));
        }
    }
    @Test public void ordinaryUncontrolledTasksNotMisrouted() {
        for(String q:new String[]{
            "No controlamos el horno. ¿Qué hora es?",
            "No medimos la harina. Escribe una historia sobre pan.",
            "Controlamos todas las variables. ¿Cuál es la conclusión segura?",
            "¿Qué conclusión tiene el cuento?",
            "No se controlaron las luces. Dime el resultado del partido."}) {
            assertFalse(q,EpistemicPromptFocus.uncontrolledComparison(q));
        }
    }
}
