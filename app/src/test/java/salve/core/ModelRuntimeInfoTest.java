package salve.core;

import org.junit.Test;
import static org.junit.Assert.*;

public class ModelRuntimeInfoTest {
    @Test public void answersModelQuestionsInTextAndVoiceWithoutGeneratingAGuess() {
        for (String question : new String[]{"¿Qué modelo estás usando?", "qué modelo usas", "Salve, qué modelo de lenguaje utilizas",
                "¿Estás usando Dolphin o Gemma?", "modelo activo", "¿Cuál es tu modelo activo?"}) {
            assertTrue(question, ModelRuntimeInfo.isStatusQuestion(question));
        }
        assertFalse(ModelRuntimeInfo.isStatusQuestion("Descarga Dolphin y explícamelo"));
        assertFalse(ModelRuntimeInfo.isStatusQuestion("Qué modelo de teléfono me recomiendas"));
        assertFalse(ModelRuntimeInfo.isStatusQuestion("Dime qué modelo usas para hacer un ejemplo de programación"));
    }
    @Test public void pureLiveStatusVariantsUseTheExistingReceiptWithoutSwallowingOtherTasks() {
        for (String question : new String[]{"Que modelo estas usando ahora mismo?",
                "Cual es tu modelo activo y que backend estas usando?",
                "Salve, ¿qué modelo de lenguaje utilizas ahora mismo?",
                "¿Qué modelo usas y cuál es tu backend activo?",
                "¿Qué backend estás usando actualmente?"}) {
            assertTrue(question, ModelRuntimeInfo.isStatusQuestion(question));
        }
        for (String question : new String[]{"Y aparte del modelo, como te llamas en esta conversacion?",
                "Como quieres que te llame?", "Traduce: que modelo estas usando ahora mismo",
                "Que modelo estas usando ahora mismo y dibuja una luna",
                "Cual es tu modelo activo y abre WhatsApp",
                "Cual es tu modelo activo y que backend usa mi ordenador?",
                "Que modelo estas usando ahora mismo y que recuerdas de Bryan?",
                "Imagina que modelo usas ahora mismo", "Que modelo de telefono me recomiendas"}) {
            assertFalse(question, ModelRuntimeInfo.isStatusQuestion(question));
        }
    }
    @Test public void eachTurnReceivesTheCurrentModelNotTheHistoricalName() {
        String big = ModelRuntimeInfo.context("/models/Dolphin3.0-Llama3.1-8B-Q4_K_M-fd2736a.gguf");
        String small = ModelRuntimeInfo.context("/models/Dolphin3.0-Llama3.2-3B-Q4_K_M-ac6b1ee.gguf");
        String gemma = ModelRuntimeInfo.context("/models/gemma-4-E2B-it-6e5c4f1.litertlm");
        assertTrue(big.contains(LocalModelPolicy.PRIMARY));
        assertTrue(small.contains(LocalModelPolicy.LIGHT));
        assertFalse(small.contains(LocalModelPolicy.PRIMARY));
        assertTrue(gemma.contains(LocalModelPolicy.FALLBACK));
        assertTrue(ModelRuntimeInfo.name("/models/imported-1.gguf").startsWith("Modelo importado"));
        assertEquals("ningún modelo local", ModelRuntimeInfo.name(null));
    }
    @Test public void inventoryKnowsHerOwnFunctionsAndSpeaksToTheUser() {
        String context = ModelRuntimeInfo.context("/models/gemma-4-E2B-it-6e5c4f1.litertlm");
        for (String own : new String[] {"Fourier", "cuentos", "memoria", "modo oídos", "mapa de la mente",
                "cuerpo astral", "vestuario", "ajedrez", "abrir PR", "WhatsApp", "Spotify"})
            assertTrue(own, context.contains(own));
        assertFalse("habla con Bryan, no de Bryan", context.contains("para que Bryan lo revise"));
        assertFalse("sin límites de longitud", context.contains("breve") || context.contains("una o dos frases"));
    }
    @Test public void compactContextGetsTheShortInventory() {
        String context = ModelRuntimeInfo.context("/models/gemma-4-E2B-it-6e5c4f1.litertlm");
        String compact = ModelRuntimeInfo.forContext(context, GgufContextPolicy.COMPACT);
        assertTrue(compact.length() < context.length() - 900);
        assertTrue(compact.contains("Fourier"));
        assertEquals(context, ModelRuntimeInfo.forContext(context, GgufContextPolicy.STANDARD));
        assertTrue(ModelRuntimeInfo.CAPABILITIES_SHORT.length() < 700);
    }
    @Test public void structuredDialogueUsesLiveCatalogNotUnsolicitedInventory() {
        String context = ModelRuntimeInfo.cognitiveContext();
        assertTrue(context.contains("TOOL_CATALOG"));
        assertTrue(context.contains("no prueba incapacidad permanente"));
        assertFalse(context.contains("Tuyo"));
        assertFalse(context.contains("Salventes"));
        assertFalse(context.contains("LO QUE SABES HACER"));
        assertFalse(context.contains("DATOS ACTUALES DEL MOTOR"));
    }
    @Test public void providerIsCapturedWithTheResponseNotReadLaterFromPreferences() {
        ModelResult response = ModelResult.success("Hola", 7).withProvider(LocalModelPolicy.LIGHT);
        assertEquals(LocalModelPolicy.LIGHT, response.getProvider());
        assertEquals("Hola", response.getText());
        assertEquals(7, response.getLatencyMillis());
        assertTrue(response.isSuccess());
    }
    @Test public void researchContextDoesNotInjectInferenceIdentity() {
        String context = ModelRuntimeInfo.researchContext();
        assertFalse(context.contains("Gemma"));
        assertFalse(context.contains("DATOS ACTUALES DEL MOTOR"));
        assertFalse(context.contains("LO QUE SABES HACER"));
        assertTrue(context.contains("evidencia"));
        assertTrue(context.contains("identidad personal"));
        assertTrue(ModelRuntimeInfo.context("/models/gemma-4-E2B-it-6e5c4f1.litertlm").contains("DATOS ACTUALES DEL MOTOR"));
    }
}
