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

    private static final String ACTUAL="En este ejercicio temporal las fichas Azur valen 4 y las Nacar 7 puntos. Un premio exige al menos 18 puntos. Si tengo dos Azur y una Nacar, me llega? Cuantos puntos faltan? No guardes este ejercicio como recuerdo personal.";

    @Test public void actualWeightedExerciseUsesDeclaredValuesNotTheModelTotal() {
        WeightedUnitGrounding.Proof p=WeightedUnitGrounding.parse(ACTUAL);
        assertNotNull(p); assertEquals(15,p.total); assertEquals(3,p.missing);
        assertTrue(MathGrounding.promptBlock(ACTUAL).contains("2×4 + 1×7 = 15"));
        assertNotNull(MathGrounding.problem(ACTUAL,"No, te llegan 11 puntos. Faltan 7."));
        assertTrue(MathGrounding.ensureResult(ACTUAL,"Te llegan 11 puntos.").contains("faltan 3"));
    }
    @Test public void unseenNamesReversedOrderAndThresholdGeneralize() {
        String q="Las tarjetas rojas valen 3 y las verdes valen 5 puntos. Un objetivo exige al menos 19 puntos. Si tengo dos verdes y tres rojas, ¿alcanzo el objetivo? ¿Cuántos puntos faltan?";
        WeightedUnitGrounding.Proof p=WeightedUnitGrounding.parse(q);
        assertNotNull(p); assertEquals(19,p.total); assertEquals(0,p.missing);
        assertTrue(p.answer().contains("Sí, alcanzas"));
        assertTrue(p.answer().contains("2×5 + 3×3"));
        assertEquals(2,WeightedUnitGrounding.parse(q.replace("19 puntos","21 puntos")).missing);
    }
    @Test public void incompleteOrDifferentRulesNeverTriggerTheTool() {
        assertNull(WeightedUnitGrounding.parse(ACTUAL.replace("una Nacar","una Marfil")));
        assertNull(WeightedUnitGrounding.parse(ACTUAL.replace("7 puntos","7 puntos cada dos fichas")));
        assertNull(WeightedUnitGrounding.parse(ACTUAL.replace("al menos","como máximo")));
        assertNull(WeightedUnitGrounding.parse(ACTUAL+" Haz otra cosa."));
        assertEquals("Respuesta.",MathGrounding.ensureResult("¿Qué son las fichas Azur?", "Respuesta."));
    }

    @Test public void laboratoryReceiptShowsOnlyNumericalEvidence() {
        String receipt=MathGrounding.weightedReceipt(ACTUAL,"No, te llegan 11 puntos. Faltan 7.");
        assertNotNull(receipt);
        assertTrue(receipt.contains("2×4 + 1×7"));
        assertTrue(receipt.contains("Total comprobado: 15"));
        assertTrue(receipt.contains("Puntos faltantes: 3"));
        assertTrue(receipt.contains("no coincide"));
        assertFalse(receipt.toLowerCase(java.util.Locale.ROOT).contains("azur"));
        assertFalse(receipt.contains("te llegan 11"));
        assertNull(MathGrounding.weightedReceipt("hola", "4"));
    }
}
