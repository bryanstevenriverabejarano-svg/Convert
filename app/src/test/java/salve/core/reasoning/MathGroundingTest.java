package salve.core.reasoning;

import static org.junit.Assert.*;

import org.junit.Test;

public class MathGroundingTest {
    @Test public void onlyExplicitCalculationsAreGrounded() {
        assertEquals("397,8", MathGrounding.requested("¿Cuánto es el 17% de 2.340?").spanish());
        assertEquals("4140", MathGrounding.requested("calcula 345 por 12").spanish());
        assertEquals("4140", MathGrounding.requested("345*12").spanish());
        assertNull(MathGrounding.requested("¿cuánto es la distancia a la luna?"));
        assertNull(MathGrounding.requested("hola, ¿qué tal?"));
        assertNull(MathGrounding.requested("llama a mamá"));
        assertEquals("", MathGrounding.promptBlock("¿cómo estás?"));
        assertTrue(MathGrounding.promptBlock("cuánto es 2 elevado a 10").contains("= 1024"));
    }

    @Test public void draftWithoutTheExactResultIsCorrected() {
        String input = "¿cuánto es 17% de 2340?";
        assertNull(MathGrounding.problem(input, "El 17 % de 2.340 es 397,8."));
        assertNull(MathGrounding.problem(input, "Son 397,80 euros."));
        assertNotNull(MathGrounding.problem(input, "Aproximadamente 400."));
        assertNotNull(MathGrounding.problem(input, "Es 397."));
    }

    @Test public void falseEquationsInAnyDraftAreCaught() {
        assertNotNull(MathGrounding.problem("explícame la multiplicación", "Por ejemplo, 12 x 13 = 146."));
        assertNull(MathGrounding.problem("explícame la multiplicación", "Por ejemplo, 12 x 13 = 156."));
        assertNull(MathGrounding.problem("explícame la división", "1 / 3 = 0,33 aproximadamente."));
        assertNull(MathGrounding.problem("hola", "Hoy es 27-10-2026."));
    }

    @Test public void lastResortAppendsTheExactValue() {
        assertEquals("Es 397,8.", MathGrounding.ensureResult("¿cuánto es 17% de 2340?", "Es 397,8."));
        assertTrue(MathGrounding.ensureResult("¿cuánto es 17% de 2340?", "Unos 400.").endsWith("= 397,8."));
        assertEquals("Hola.", MathGrounding.ensureResult("hola", "Hola."));
    }

    @Test public void sumAndDifferenceRequireBothConstraintsAndTheRequestedItem() {
        String q = "Una libreta y un lápiz cuestan 4,80 euros. La libreta cuesta 90 céntimos más que el lápiz. ¿Cuánto cuesta ";
        assertTrue(MathGrounding.verifiedPair(q+"el lápiz?").startsWith("Cuesta 1,95 €"));
        assertTrue(MathGrounding.verifiedPair(q+"la libreta?").startsWith("Cuesta 2,85 €"));
        assertTrue(MathGrounding.verifiedPair("Un bol y una taza cuestan 1.10 €. La taza cuesta un euro más que el bol. ¿Cuánto cuesta el bol?").contains("0,05 €"));
        assertNull(MathGrounding.verifiedPair(q+"el papel?"));
        assertNull(MathGrounding.verifiedPair(q.replace("90","91")+"el lápiz?"));
        assertNull(MathGrounding.verifiedPair(q.replace("90","900")+"el lápiz?"));
        assertNull(MathGrounding.verifiedPair(q+"el lápiz? Y calcula el descuento."));
    }
    @Test public void wrongEquationIsRemovedEvenIfItMentionsTheRightValue() {
        assertEquals("Resultado exacto: 2+3 = 5.",MathGrounding.ensureResult("2+3","2+3 = 6, o quizás 5."));
    }

    @Test public void calendarWrapsBothWaysAndRejectsExtraPremises() {
        assertTrue(MathGrounding.verifiedWeekday("Si anteayer fue sábado, ¿qué día será mañana?").endsWith("martes."));
        assertTrue(MathGrounding.verifiedWeekday("Si mañana es lunes, ¿qué día fue anteayer?").endsWith("viernes."));
        assertNull(MathGrounding.verifiedWeekday("Si mañana es lunes y Juan miente, ¿qué día es hoy?"));
        assertNull(MathGrounding.verifiedWeekday("¿Qué día será mañana?"));
    }

    @Test public void contradictionsAndUnverifiedConclusionsUseCalculatorReceipt() {
        String[] drafts = {"El 5 no es la respuesta, es 6.", "2+3=5, pero resultado 6.",
                "5 o 6.", "Es 5. No, espera: 6.", "Es 5 y es mayor que 6.", "Usamos el 5 para obtener 6.", "5, quizá.",
                "El resultado no es 5.", "2+3 = 5 = 6."};
        for (String draft : drafts) {
            assertNotNull(draft, MathGrounding.problem("2+3", draft));
            assertEquals("Resultado exacto: 2+3 = 5.", MathGrounding.ensureResult("2+3", draft));
        }
        assertEquals("Es 5.", MathGrounding.ensureResult("2+3", "Es 5."));
        assertEquals("Resultado exacto: 2+3 = 5.", MathGrounding.ensureResult("2+3", null));
    }
    @Test public void checksFullEquationAndRetainsPrecisionLabel() {
        assertNull(MathGrounding.problem("ejemplo", "2 + 3 * 4 = 14."));
        assertNotNull(MathGrounding.problem("ejemplo", "2 + 3 * 4 = 12."));
        assertNull(MathGrounding.problem("ejemplo", "-2 + 3 = 1."));
        assertNotNull(MathGrounding.problem("ejemplo", "-2 + 3 = 5."));
        assertNull(MathGrounding.requested("calcula 1,2,3+4"));
        assertEquals("0,5", MathGrounding.requested("50%").spanish());
        assertEquals("Resultado exacto: 1/1000000000000 = 1E-12.",
                MathGrounding.ensureResult("1/1000000000000", "Es 0."));
        assertEquals("Resultado aproximado: 1/3 ≈ 0,3333333333.",
                MathGrounding.ensureResult("1/3", "Resultado exacto: 0,3333333333."));
    }
}
