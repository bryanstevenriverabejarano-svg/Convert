package salve.core.cognition;

import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.conversation.TurnChecks;

public class TeachingPromiseOnlyTest {
    private static final String REQUEST = "Hola Salve, quiero aprender contigo. Ensename el principio del coste de oportunidad con una analogia cotidiana, su limite y una aplicacion diferente. Cuatro frases.";
    private static final String PROMISE = "¡Hola! Me encanta que quieras aprender conmigo. El coste de oportunidad es un concepto fundamental para entender cómo tomamos decisiones, y te lo explicaré con una analogía cotidiana, su límite y una aplicación diferente, en cuatro frases.";

    @Test public void actualLongPromiseGetsOneExistingReviewerCorrection() {
        assertTrue(TeachingPromptFocus.relevant(REQUEST));
        assertFalse("legacy short announcement misses this", TurnChecks.announcesOnly(PROMISE));
        assertTrue(TeachingPromptFocus.promiseOnly(REQUEST, PROMISE));
        assertTrue(TurnChecks.problem(REQUEST, PROMISE, false).contains("sin hacerlo"));
    }

    @Test public void detectsDifferentTopicAndShortPromise() {
        String q = "Enséñame un principio de física con ejemplos y una analogía.";
        assertTrue(TeachingPromptFocus.promiseOnly(q, "Claro. Te lo explicaré con una analogía y un ejemplo nuevo."));
        assertTrue(TeachingPromptFocus.promiseOnly(q, "Es un placer ayudarte. Voy a explicarte con ejemplos."));
        assertTrue(TeachingPromptFocus.promiseOnly(q, "El empuje es un concepto importante. Lo explicaré con un ejemplo."));
    }

    @Test public void ordinaryGreetingAndActualContentRemain() {
        assertFalse(TeachingPromptFocus.promiseOnly(REQUEST, "¡Hola! El coste de oportunidad es el valor de la mejor alternativa a la que renuncias."));
        String response = PROMISE + " Si tienes una hora y eliges estudiar, renuncias al mejor uso alternativo de esa hora.";
        assertFalse(TeachingPromptFocus.promiseOnly(REQUEST, response));
        assertFalse(TeachingPromptFocus.promiseOnly(REQUEST, "Te lo explicaré con un ejemplo: si compras un libro, renuncias a otras opciones."));
        assertFalse(TeachingPromptFocus.promiseOnly(REQUEST, "El principio es un concepto fundamental que relaciona decisiones con sus consecuencias, y te lo explicaré con una analogía."));
    }

    @Test public void doesNotEvaluateOrdinaryInitiativeOrMedia() {
        assertFalse(TeachingPromptFocus.promiseOnly("Hola, ¿qué te apetece hacer?", PROMISE));
        assertFalse(TeachingPromptFocus.promiseOnly("Enséñame una foto de una iguana.", PROMISE));
        assertFalse(TeachingPromptFocus.promiseOnly(REQUEST, "Me encanta que quieras aprender conmigo."));
    }
}