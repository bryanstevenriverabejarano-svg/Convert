package salve.core.cognition;

import org.junit.Test;
import static org.junit.Assert.*;

public class SyntheticLogicExplanationTest {
    private static SyntheticContradictionCheck.Result compare(String a, String b) {
        return SyntheticContradictionCheck.check("En un ejemplo ficticio una nota dice que " + a
                + " y otra que " + b + ". Comparten palabras. Basta para dar ambas por ciertas? Explica.");
    }

    @Test public void acceptsOnlyModelWordingMatchingOppositePolarityAndTruthLimit() {
        SyntheticContradictionCheck.Result checked = compare("Mateo tiene una mochila verde", "Mateo no tiene mochila verde");
        String text = "Las dos notas son incompatibles si describen la misma situación y momento. Compartir palabras no demuestra que ambas sean ciertas.";
        assertEquals(text, SyntheticLogicExplanation.checkedText(checked, text));
        String another = "Una nota afirma la misma proposición y la otra la niega. Necesitamos más pruebas para determinar la verdad.";
        assertEquals(another, SyntheticLogicExplanation.checkedText(checked, another));
        assertFalse(SyntheticLogicExplanation.prompt(checked).contains("Mateo"));
        assertFalse(SyntheticLogicExplanation.prompt(checked).contains("mochila"));
        assertTrue(SyntheticLogicExplanation.prompt(checked).contains("nota 1 = P; nota 2 = ¬P"));
    }

    @Test public void differentSubjectCannotBeCalledAProvenContradiction() {
        SyntheticContradictionCheck.Result checked = compare("Mateo tiene una mochila verde", "Clara no tiene mochila verde");
        assertEquals(SyntheticContradictionCheck.Relation.DIFFERENT_PROPOSITIONS, checked.relation);
        String right = "Las notas hablan de proposiciones distintas. Sin pruebas no sabemos cuál es cierta.";
        assertEquals(right, SyntheticLogicExplanation.checkedText(checked, right));
        assertNull(SyntheticLogicExplanation.checkedText(checked,
                "Las notas se contradicen si describen la misma situación y momento. Sin pruebas no sabemos cuál es cierta."));
        assertTrue(SyntheticLogicExplanation.prompt(checked).contains("nota 2 = ¬Q"));
    }

    @Test public void samePolarityDoesNotMeanVerifiedTruth() {
        SyntheticContradictionCheck.Result negative = compare("Nora no tiene reloj", "Nora no tiene un reloj");
        String good = "Ambas notas niegan la misma proposición. Compartir palabras no prueba que ambas sean ciertas.";
        assertEquals(good, SyntheticLogicExplanation.checkedText(negative, good));
        assertNull(SyntheticLogicExplanation.checkedText(negative,
                "Ambas notas afirman la misma proposición. Compartir palabras no prueba que ambas sean ciertas."));
        SyntheticContradictionCheck.Result positive = compare("Nora tiene reloj", "Nora tiene un reloj");
        assertNull(SyntheticLogicExplanation.checkedText(positive, good));
        String goodPositive = "Ambas notas afirman la misma proposición. No basta con compartir palabras para dar ambas por ciertas.";
        assertEquals(goodPositive, SyntheticLogicExplanation.checkedText(positive, goodPositive));
    }

    @Test public void rejectsWrongEmptyAmbiguousAndExtraClaimsInsteadOfGuessingMeaning() {
        SyntheticContradictionCheck.Result checked = compare("Mateo tiene una mochila verde", "Mateo no tiene mochila verde");
        for (String invalid : new String[] {
                null, "", " ", "Las dos notas son ciertas.",
                "Las notas son incompatibles. Sin pruebas no sabemos cuál es cierta.",
                "Las notas son incompatibles sí describen la misma situación y momento. Sin pruebas no sabemos cuál es cierta.",
                "Las proposiciones son distintas. Sin pruebas no sabemos cuál es cierta.",
                "Las notas contienen afirmaciones opuestas. Compartir palabras demuestra que ambas sean ciertas.",
                "Las notas contienen afirmaciones opuestas. Sin pruebas no sabemos cuál es cierta. La primera es cierta.",
                "Las notas contienen afirmaciones opuestas. Sin pruebas no sabemos cuál es cierta, pero confío en la primera.",
                "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"web.search\",\"arguments\":{}}}",
                "Las notas contienen afirmaciones opuestas. Necesitamos pruebas para saber cuál es cierta." + "a".repeat(300)
        }) assertNull(invalid, SyntheticLogicExplanation.checkedText(checked, invalid));
    }
}
