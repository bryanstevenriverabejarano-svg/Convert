package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;

public class InternalHeadingHygieneTest {
    @Test public void actualModelHeadingIsOnlyPresentationPrefix(){
        String raw="Me interesa esa reflexión.\n\n**SELF_MODEL:** Desde mi perspectiva, resulta interesante.";
        assertEquals("Me interesa esa reflexión.\n\nDesde mi perspectiva, resulta interesante.",InternalHeadingHygiene.clean("¿Qué te parece?",raw));
        assertEquals("No pude verificar la fuente.\nNo se autorizó la acción.",InternalHeadingHygiene.clean("¿Qué pasó?","TASK_STATE: No pude verificar la fuente.\n**SELF_MODEL**: No se autorizó la acción."));
        assertEquals("No voy a fingir una respuesta.",InternalHeadingHygiene.clean("¿Puedes ayudarme?","**TASK_STATE:** No voy a fingir una respuesta."));
    }
    @Test public void explicitTechnicalRequestsAndLiteralQuotesArePreserved(){
        String raw="**SELF_MODEL:** Es una etiqueta interna usada para descripción.";
        assertEquals(raw,InternalHeadingHygiene.clean("Explícame SELF_MODEL.",raw));
        assertEquals(raw,InternalHeadingHygiene.clean("Dame un ejemplo de código.",raw));
        String quoted="Leí la frase «SELF_MODEL: descripción».\n> SELF_MODEL: descripción\n\u0060SELF_MODEL:\u0060 en un ejemplo.\n**SELF_MODEL** es un término técnico.";
        assertEquals(quoted,InternalHeadingHygiene.clean("¿Qué leíste?",quoted));
        String code="\u0060\u0060\u0060text\nSELF_MODEL: demo\n\u0060\u0060\u0060\nTASK_STATE: texto ordinario";
        assertEquals("\u0060\u0060\u0060text\nSELF_MODEL: demo\n\u0060\u0060\u0060\ntexto ordinario",InternalHeadingHygiene.clean("Hola",code));
        String technical="~~~yaml\nTASK_STATE: value\n~~~";
        assertEquals(technical,InternalHeadingHygiene.clean("Hola",technical));
    }
    @Test public void exactCaseAndBoundariesPreventBroadDeletion(){
        String raw="self_model: término ordinario\nA SELF_MODEL: embedded text\nSELF_MODELS: other text\nSEGURIDAD: No pude acceder\n    SELF_MODEL: código indentado";
        assertEquals(raw,InternalHeadingHygiene.clean("¿Qué sucedió?",raw));
        assertEquals("ERROR: No pude abrir el archivo.",InternalHeadingHygiene.clean("¿Qué pasó?","## TASK_STATE:\nERROR: No pude abrir el archivo.").trim());
        assertEquals("",InternalHeadingHygiene.clean("Hola","**SELF_MODEL:**"));
    }
}
