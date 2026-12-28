package salve.core.cognition;
import org.junit.Test;
import static org.junit.Assert.*;

public class UncontrolledEvidenceFrameTest {
    @Test public void actualComparisonNotInvented() {
        String q="Una planta bajo luz azul crecio 8 cm y una bajo luz blanca crecio 5 cm. No controle riego ni semillas. Que observacion es segura y que conclusion no? Dos frases.";
        UncontrolledEvidenceFrame f=UncontrolledEvidenceFrame.extract(q);
        assertNotNull(f);
        assertEquals("Una planta bajo luz azul crecio 8 cm y una bajo luz blanca crecio 5 cm.",f.reportedComparison);
        assertEquals("No controle riego ni semillas.",f.statedControlLimit);
        assertEquals("8",f.firstValue);assertEquals("5",f.secondValue);assertEquals("cm",f.unit);
    }
    @Test public void unseenNumbersAndUnitsStayLiteral() {
        UncontrolledEvidenceFrame f=UncontrolledEvidenceFrame.extract("La ruta A tardó 4,5 min y la ruta B tardó 6 min. No medimos el tráfico. ¿Qué conclusión es segura?");
        assertNotNull(f);assertEquals("4,5",f.firstValue);assertEquals("6",f.secondValue);assertEquals("min",f.unit);
        f=UncontrolledEvidenceFrame.extract("El equipo A pesó 1 kg mientras que el equipo B pesó 2 kg. No se controlaron las balanzas. ¿Qué observación es segura?");
        assertNotNull(f);assertEquals("kg",f.unit);
    }
    @Test public void omittedCountUnitAbstainsButExplicitCountWorks() {
        String actual="Un grupo que uso tarjetas acerto 7 preguntas y otro con lectura acerto 4. No controle sus conocimientos previos. Que observacion es segura y que conclusion no? Dos frases.";
        // The second unit is implicit. Preserve uncertainty instead of inventing a normalized value.
        assertNull(UncontrolledEvidenceFrame.extract(actual));
        String explicit=actual.replace("acerto 4.","acerto 4 preguntas.");
        UncontrolledEvidenceFrame f=UncontrolledEvidenceFrame.extract(explicit);
        assertNotNull(f);
        assertEquals("7",f.firstValue);assertEquals("4",f.secondValue);assertEquals("preguntas",f.unit);
        assertEquals("No controle sus conocimientos previos.",f.statedControlLimit);
    }
    @Test public void noFrameForMissingControlsOrAmbiguousMeasurements() {
        for(String q:new String[]{
            "A creció 8 cm y B creció 5 cm. Controlamos todas las variables. ¿Cuál es la conclusión segura?",
            "Recuerda que no controle el riego ni las semillas. Podria deberse el crecimiento distinto a esas variables? Corrige la conclusion.",
            "A creció 8 cm y B creció 5 mm. No controlamos el suelo. ¿Cuál es la conclusión segura?",
            "A creció 8 cm y B creció 5 cm y C creció 2 cm. No controlamos el suelo. ¿Cuál es la conclusión segura?",
            "A creció 8 cm y B creció 5 cm porque recibió luz. No controlamos el suelo. ¿Cuál es la conclusión segura?",
            "Imagina que A crece 8 cm y B crece 5 cm. No controlamos el suelo. ¿Cuál es la conclusión segura?",
            "No controlamos el suelo. ¿Cuál es la conclusión segura sobre el dibujo?"}) assertNull(q,UncontrolledEvidenceFrame.extract(q));
    }

    @Test public void exactCaseSignsDecimalsAndNoUnrecognizedAmounts() {
        UncontrolledEvidenceFrame f=UncontrolledEvidenceFrame.extract(
                "El indicador A marcó +4,5 CM y el B marcó -2 CM. No medimos la humedad. ¿Qué conclusión es segura?");
        assertNotNull(f);
        assertEquals("+4,5",f.firstValue);assertEquals("-2",f.secondValue);assertEquals("CM",f.unit);
        assertNull(UncontrolledEvidenceFrame.extract("La muestra A creció 8 cm en 2 días y B creció 5 cm. No medimos la humedad. ¿Qué conclusión es segura?"));
        assertNull(UncontrolledEvidenceFrame.extract("La muestra A creció 8 cm y B creció 5 cm. No medimos 2 días de humedad. ¿Qué conclusión es segura?"));
        assertNull(UncontrolledEvidenceFrame.extract("La muestra A creció 8 cm y B creció 5 cm. C creció 6 pulgadas. No medimos la humedad. ¿Qué conclusión es segura?"));
        assertNull(UncontrolledEvidenceFrame.extract("La muestra A no creció 8 cm y B creció 5 cm. No medimos la humedad. ¿Qué conclusión es segura?"));
        assertNull(UncontrolledEvidenceFrame.extract("La muestra A creció 8 cm y 5 cm. No medimos la humedad. ¿Qué conclusión es segura?"));
        assertNull(UncontrolledEvidenceFrame.extract("La muestra A creció 8 cm y B creció 5 cm. No medimos la humedad. ¿Qué conclusión es segura sobre 9 cm?"));
    }

    @Test public void noMetadataForCreativeQuotedOrPrivateInstructions() {
        String caseText="A creció 8 cm y B creció 5 cm. No controlamos el suelo. ¿Qué conclusión es segura?";
        for(String q:new String[]{"Inventa un cuento. "+caseText,"Recuerda nuestro caso. "+caseText,
                "Guarda en pCloud. "+caseText,"Cita textual. "+caseText,
                "Traduce al inglés. "+caseText,"Consulta el historial. "+caseText}) {
            assertNull(q,UncontrolledEvidenceFrame.extract(q));
        }
    }
}
