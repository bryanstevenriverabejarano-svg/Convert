package salve.core.conversation;

import static org.junit.Assert.*;
import java.util.Collections;
import org.junit.Test;

/** Unit-level contract for count recognition, not a model-quality verdict. */
public class TurnFocusCountedRequestTest {
    private static boolean countRequested(String input) {
        return TurnFocus.guide(input, Collections.emptyList()).contains("Entrega los ");
    }

    @Test public void recognizesExplicitRequestsAcrossDomainsAndLanguages() {
        String[] cases = {
                "Dime dos formas de usar una cuchara",
                "Quisiera dos sugerencias",
                "Dame tres de estos archivos",
                "Menciona dos de las soluciones anteriores",
                "Me darías tres variantes de una portada?",
                "Would you list two ways to organize photos?",
                "Could you name two organs involved in breathing?",
                "Give me three of the commands",
                "I would like four titles",
                "Dame dos de ellas",
                "Dame cinco números impares"
        };
        for (String q : cases) assertTrue(q, countRequested(q));
    }

    @Test public void distinguishesQuantitiesAndRangesFromFixedLists() {
        String[] cases = {
                "Dame dos mil pesos", "Give me three hundred dollars",
                "Dime dos por ciento de 500", "Dime dos con tres en decimal",
                "Dame dos páginas del texto anterior", "Dame tres cuartos de un litro",
                "Dame tres de esos euros", "Dime cuatro de tus horas libres",
                "Give me four kilograms of flour", "Dame dos o tres recomendaciones",
                "Quisiera tres o cuatro ejemplos", "Dime dos menos uno"
        };
        for (String q : cases) assertFalse(q, countRequested(q));
        assertTrue(countRequested("Dame dos ideas para un vídeo de tres a cinco minutos"));
        assertTrue(countRequested("Dame dos ejemplos, cada uno de tres a cuatro frases"));
    }

    @Test public void reviewsOnlyBareIntroWithoutReplacingValidAnswer() {
        assertTrue(TurnFocus.countedIntroOnly(2, "Puedes usar una cuchara para:"));
        assertTrue(TurnFocus.countedIntroOnly(3, "Here are the options:"));
        assertFalse(TurnFocus.countedIntroOnly(2, "Aquí tienes dos: casa y bosque."));
        assertFalse(TurnFocus.countedIntroOnly(0, "Eso sería:"));
        assertFalse(TurnFocus.countedIntroOnly(2, "Agua y papel."));
        String problem = TurnFocus.problem("Dime dos formas de usar una cuchara", "Puedes usar una cuchara para:");
        assertNotNull(problem);
        assertTrue(problem.contains("elementos"));
    }
}
