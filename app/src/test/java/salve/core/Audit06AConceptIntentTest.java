package salve.core;

import org.junit.Test;
import static org.junit.Assert.*;

public class Audit06AConceptIntentTest {
    @Test public void unknownConceptHasNoRandomConfidence() {
        ModuloComprension a = new ModuloComprension(4, 42);
        ModuloComprension b = new ModuloComprension(300, 123);
        for (int i = 0; i < 20; i++) {
            assertEquals(0.0, a.comprehensionScore("texto sintético", "concepto no registrado"), 0.0);
            assertEquals(0.0, b.comprehensionScore("texto sintético", "concepto no registrado"), 0.0);
        }
        assertFalse(a.comprende("texto sintético", "desconocido", 0.0));
        assertEquals("", a.getConceptoMasRelacionado("sin indicio"));
        assertEquals("", a.getConceptoMasRelacionado("memoria e hipótesis"));
        assertEquals("hipótesis", a.getConceptoMasRelacionado("HIPÓTESIS"));
        assertEquals(1.0, a.comprehensionScore("HIPÓTESIS", "hipótesis"), 0.0);
        assertEquals(0.0, a.comprehensionScore("memorable", "memoria"), 0.0);
    }

    @Test public void memoryAndMissionKeepOriginalCase() {
        IntentRecognizer recognizer = new IntentRecognizer();
        assertEquals("APIKey AbC", recognizer.recognize("Guarda: APIKey AbC").slots.get("frase"));
        assertEquals("Demo Aurora", recognizer.recognize("Añade misión: Demo Aurora").slots.get("mision"));
        for (String text : new String[]{"No aprendas de Gemini", "No quiero que mimetiza Python",
                "En un cuento alguien dijo: aprende de gemini", "Guarda esto?", "Aprendí que esto era cierto",
                "Modo sueño", "Guarda si mañana llueve"}) {
            assertEquals(text, IntentType.NINGUNO, recognizer.recognize(text).type);
        }
        assertEquals(IntentType.BUSCAR_WEB, recognizer.recognize("Mimetiza Arquitectura Hexagonal").type);
    }
}
