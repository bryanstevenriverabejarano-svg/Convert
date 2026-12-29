package salve.core.cognition;

import com.google.gson.JsonObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class RuntimeDiagnosticScopeTest {
    @Test public void actualOperationalInspectionIsExplicit() {
        for (String input : new String[]{
                "¿Cómo estás de RAM?","¿Cuánta RAM tienes disponible?","¿Qué modelo estás usando?",
                "Muéstrame tu estado operativo", "¿Por qué has usado la CPU?", "¿Qué te pasa con tu micrófono?",
                "Mide tu latencia", "¿y la RAM?", "Modelo activo", "¿Por qué tardas tanto?" })
            assertTrue(input,RuntimeDiagnosticScope.requested(input));
    }
    @Test public void ordinaryAndEducationalTurnsAreNotOperationalInspection() {
        for (String input : new String[]{
                "Hola, quería hablar contigo hoy", "¿Cómo estás?", "¿Qué te pasa?", "¿Quién eres?",
                "¿Qué significa tu nombre?", "¿Cómo aprende una IA?", "¿Qué es la RAM?",
                "Explica la diferencia entre CPU y NPU", "¿Qué modelo me recomiendas para un ordenador?",
                "Recuerda nuestro proyecto Nuvarel", "Dibuja un círculo", "Calcula 7 por 9",
                "Mi ordenador tiene 16 GB de RAM. ¿Qué significa eso?" })
            assertFalse(input,RuntimeDiagnosticScope.requested(input));
    }
    @Test public void nameContrastIsNotTechnicalInspectionButMixedRequestsRemainTechnical() {
        assertFalse(RuntimeDiagnosticScope.requested("Y aparte del modelo, como te llamas en esta conversacion?"));
        assertFalse(RuntimeDiagnosticScope.requested("Como quieres que te llame?"));
        assertFalse(RuntimeDiagnosticScope.requested("Mas alla del modelo, como puedo llamarte?"));
        assertTrue(RuntimeDiagnosticScope.requested("Aparte del modelo, dime tu RAM y como te llamas"));
        assertTrue(RuntimeDiagnosticScope.requested("Que modelo estas usando ahora mismo?"));
    }
    @Test public void stateCopyPreservesOnlyTaskAndIdentity() {
        JsonObject state=new JsonObject(), participant=new JsonObject();
        state.addProperty("ram_available",1234);
        state.addProperty("source","Android/controller");
        state.addProperty("phase","before_inference");
        state.addProperty("pending_action","none");
        participant.addProperty("address_rule","Interlocutor declarado: Nouclau");
        state.add("TURN_PARTICIPANT",participant);
        JsonObject ordinary=RuntimeDiagnosticScope.hide(state);
        assertTrue(RuntimeDiagnosticScope.hidden(ordinary));
        assertEquals(state.get("pending_action"),ordinary.get("pending_action"));
        assertEquals(participant,ordinary.get("TURN_PARTICIPANT"));
        assertFalse(ordinary.has("ram_available"));
        assertFalse(ordinary.has("phase"));
        assertFalse(ordinary.has("source"));
        assertTrue(state.has("ram_available"));
    }
    @Test public void onlyKnownTechnicalSectionIsRemoved() {
        String core="CONVERSACIÓN\nUna regla propia.\nMETACOGNICIÓN TÉCNICA\nVisible solo en diagnóstico.\nDELIBERACIÓN INTERNA\nUna estrategia.";
        String ordinary=RuntimeDiagnosticScope.ordinaryCore(core);
        assertTrue(ordinary.contains("Una regla propia."));
        assertTrue(ordinary.contains("Una estrategia."));
        assertFalse(ordinary.contains("Visible solo en diagnóstico."));
        assertEquals("Mi núcleo personalizado",RuntimeDiagnosticScope.ordinaryCore("Mi núcleo personalizado"));
    }
}
