package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;

public class CodeDraftRequestTest {
    @Test public void actualRegressionIsConversationNotDraftAction() {
        String actual = "Salve, cambiemos de tema un momento. Si quisieras comprobar el resultado de un programa sencillo, "
                + "que necesitarias observar antes de considerarlo correcto? Solo conversemos, no ejecutes nada.";
        assertFalse(CodeDraftRequest.offered(actual));
        assertFalse(CodeDraftRequest.offered("¿Qué pruebas necesita un programa para considerarse correcto?"));
        assertFalse(CodeDraftRequest.offered("Si pudieras programar, ¿cómo aprenderías a hacerlo?"));
        assertFalse(CodeDraftRequest.offered("Aprende a programar: dime cómo empezarías."));
        assertFalse(CodeDraftRequest.offered("¿Sabes programar?"));
        assertFalse(CodeDraftRequest.offered("¿Puedes programar?"));
    }

    @Test public void negationsAndConversationOnlyOverrideAnOtherwiseDirectRequest() {
        assertFalse(CodeDraftRequest.offered("No escribas código ni ejecutes nada."));
        assertFalse(CodeDraftRequest.offered("Programa una función, pero no ejecutes nada."));
        assertFalse(CodeDraftRequest.offered("Escribe código para esto; solo conversemos."));
        assertFalse(CodeDraftRequest.offered("Escribe un script sin internet."));
        assertFalse(CodeDraftRequest.offered("Quiero que programes una función; simplemente quiero saber cómo lo harías."));
    }

    @Test public void quotationsAndOtherMeaningsAreNotDraftRequests() {
        assertFalse(CodeDraftRequest.offered("La frase es: «escribe código para sumar»."));
        assertFalse(CodeDraftRequest.offered("«Programa una función» es un ejemplo de orden."));
        assertFalse(CodeDraftRequest.offered("Programa una alarma para mañana."));
        assertFalse(CodeDraftRequest.offered("Programa de televisión de esta noche."));
        assertFalse(CodeDraftRequest.offered("Crea un programa de ejercicios."));
        assertFalse(CodeDraftRequest.offered("Escribe una clase de historia."));
        assertFalse(CodeDraftRequest.offered("Escribe una función cuadrática."));
        assertFalse(CodeDraftRequest.offered("¿Podrías programar una función si pudieras?"));
        assertFalse(CodeDraftRequest.offered("En el cuento la protagonista escribe código."));
    }

    @Test public void directRequestsStillOpenTheDraftDeskWithoutGrantingExecution() {
        assertTrue(CodeDraftRequest.offered("Programa una función que sume dos números."));
        assertTrue(CodeDraftRequest.offered("Salve, escribe código para calcular la media."));
        assertTrue(CodeDraftRequest.offered("Por favor, genera un script de Python para ordenar números."));
        assertTrue(CodeDraftRequest.offered("¿Podrías escribir un programa sencillo que compruebe un número primo?"));
        assertTrue(CodeDraftRequest.offered("Quiero que programes una calculadora."));
        assertTrue(CodeDraftRequest.offered("Escribe en Java una función para convertir unidades."));
        assertTrue(CodeDraftRequest.offered("Programa un algoritmo en C++ para ordenar enteros."));
        assertTrue(CodeDraftRequest.offered("Salve, ¿podrías escribir una función en Kotlin para sumar?"));
    }
}
