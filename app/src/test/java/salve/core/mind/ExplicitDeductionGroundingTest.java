package salve.core.mind;

import org.junit.Test;
import static org.junit.Assert.*;

public class ExplicitDeductionGroundingTest {
    private static final String ACTUAL_NEGATIVE="Ejercicio ficticio independiente: Todos los robots de tipo Z tienen ruedas. Ninguno de los objetos de la caja azul tiene ruedas. Puede haber un robot tipo Z en la caja azul? Responde en dos frases.";
    private static final String ACTUAL_AMBIGUOUS="Ejercicio ficticio de logica: Todos los lagos de esta isla son profundos. Algunas aguas profundas son saladas. Se deduce necesariamente que algun lago de la isla es salado? Explica por que.";

    @Test public void actualNegativeSyllogismUsesExistingOracleAndDoesNotInventExistence(){
        ExplicitDeductionGrounding.Result p=ExplicitDeductionGrounding.evaluate(ACTUAL_NEGATIVE);
        assertNotNull(p);
        assertEquals(ExplicitDeductionGrounding.Status.REFUTED,p.status);
        assertEquals(ExplicitDeductionGrounding.Mode.POSSIBILITY,p.mode);
        assertTrue(p.answer().startsWith("No,"));
        assertTrue(p.answer().contains("ruedas"));
        assertTrue(p.answer().contains("caja azul"));
        assertTrue(p.answer().contains("no se cruzan"));
        assertFalse(p.receipt().contains("ruedas"));
        assertFalse(p.receipt().contains("caja"));
        assertEquals(2,p.answer().split("[.] ").length);
        CategoricalDeduction.Form form=CategoricalDeduction.parse(ACTUAL_NEGATIVE);
        assertNotNull(form);
        assertEquals(CategoricalDeduction.QueryKind.POSSIBILITY,form.kind);
        CategoricalDeduction.Receipt proof=CategoricalDeduction.verify(ACTUAL_NEGATIVE,form.premise1,form.premise2,form.query);
        assertEquals(CategoricalDeduction.Outcome.REFUTED,proof.outcome);
        assertEquals(0,proof.trueWitness);
        assertTrue(proof.falseWitness!=0);
        assertNull(CategoricalDeduction.verify(ACTUAL_NEGATIVE,form.premise1,form.premise2,
                new CategoricalDeduction.Clause(form.query.subject,form.query.predicate,CategoricalDeduction.Quantifier.NONE)));
    }

    @Test public void distinguishesRefutationFromUnprovenAndPreservesEmptySets(){
        String under="Ejercicio de lógica: Todos los robots tienen ruedas. Algunos objetos de la caja azul tienen ruedas. ¿Puede haber un robot en la caja azul?";
        ExplicitDeductionGrounding.Result p=ExplicitDeductionGrounding.evaluate(under);
        assertNotNull(p);
        assertEquals(ExplicitDeductionGrounding.Status.UNDERDETERMINED,p.status);
        assertTrue(p.answer().startsWith("Sí, es posible pero no queda demostrado"));
        String unproven="Ejercicio de lógica: Todos los robles son árboles. Algunos árboles son verdes. ¿Se deduce necesariamente que algunos robles son verdes?";
        p=ExplicitDeductionGrounding.evaluate(unproven);
        assertNotNull(p);
        assertEquals(ExplicitDeductionGrounding.Status.UNDERDETERMINED,p.status);
        assertTrue(p.answer().startsWith("No se deduce necesariamente"));
        // Universal statements alone never grant an existential assumption.
        String empty="Ejercicio de lógica: Todos los robles son árboles. Todos los árboles son verdes. ¿Se deduce necesariamente que algunos robles son verdes?";
        assertEquals(ExplicitDeductionGrounding.Status.UNDERDETERMINED,ExplicitDeductionGrounding.evaluate(empty).status);
        String entailed="Ejercicio de lógica: Todos los robles son árboles. Todos los árboles son verdes. ¿Se deduce necesariamente que todos los robles son verdes?";
        assertEquals(ExplicitDeductionGrounding.Status.ENTAILED,ExplicitDeductionGrounding.evaluate(entailed).status);
        String inconsistent="Ejercicio de lógica: Todos los objetos alfa son beta. Algunos objetos alfa no son beta. ¿Se deduce que algunos objetos alfa son beta?";
        assertEquals(ExplicitDeductionGrounding.Status.INCONSISTENT,ExplicitDeductionGrounding.evaluate(inconsistent).status);
    }

    @Test public void differentNamedSetsAndDirectionsGeneralize(){
        String newCase="Otro ejercicio ficticio independiente: Todas las arañas tienen patas. Ninguno de los objetos del recipiente rojo tiene patas. ¿Puede haber una araña en el recipiente rojo?";
        // The common del contraction maps to the same explicit location.
        assertEquals(ExplicitDeductionGrounding.Status.REFUTED,ExplicitDeductionGrounding.evaluate(newCase).status);
        String some="Ejercicio de lógica: Algunos gatos son animales. Ningún animal es planta. ¿Se deduce que algunos gatos no son plantas?";
        assertEquals(ExplicitDeductionGrounding.Status.ENTAILED,ExplicitDeductionGrounding.evaluate(some).status);
    }

    @Test public void abstainsOnUntypedOrExtraEntitiesRatherThanGuessingWorldFacts(){
        // 'Aguas profundas' and 'lagos profundos' are not automatically the
        // same set. The actual S289 response may still reason conversationally.
        assertNull(ExplicitDeductionGrounding.evaluate(ACTUAL_AMBIGUOUS));
        assertNull(CategoricalDeduction.parse("Ejercicio de lógica: Todos los papa son beta. Algunos papá son gamma. ¿Se deduce que algunos papa son gamma?"));
        for(String q:new String[]{
                ACTUAL_NEGATIVE.substring("Ejercicio ficticio independiente: ".length()),
                "Inventa un cuento sobre robots. Todos los robots tienen ruedas. Ningún objeto de la caja azul tiene ruedas. Puede haber un robot en la caja azul?",
                "Ejercicio ficticio independiente: Todos los robots tienen ruedas. Ningún objeto de la caja azul tiene ruedas. Puede haber un androide en la caja azul?",
                "Ejercicio ficticio independiente: Todos los robots tienen ruedas. Ningún objeto de la caja azul tiene ruedas. Puede haber un robot en la caja verde?",
                "Ejercicio de lógica: La mayoría de los robots tienen ruedas. Ningún objeto de la caja azul tiene ruedas. Puede haber un robot en la caja azul?",
                "Ejercicio de lógica: Todos los robots tienen ruedas excepto los rojos. Ningún objeto de la caja azul tiene ruedas. Puede haber un robot en la caja azul?",
                "Ejercicio de lógica: Todos los robles son árboles. Algunos pájaros son verdes. ¿Se deduce que algunos robles son verdes?",
                "Ejercicio de lógica: Todos los robots tienen ruedas. Ningún objeto de la caja azul tiene ruedas. Algunos robots son rojos. Puede haber un robot en la caja azul?"
        })assertNull(q,ExplicitDeductionGrounding.evaluate(q));
    }
    @Test public void actualEntryPointUsesTheExistingVerifiedNativePolicy() throws Exception {
        java.nio.file.Path source = java.nio.file.Paths.get("src/main/java/salve/core/MotorConversacional.java");
        if (!java.nio.file.Files.exists(source))
            source = java.nio.file.Paths.get("app/src/main/java/salve/core/MotorConversacional.java");
        String motor = new String(java.nio.file.Files.readAllBytes(source), java.nio.charset.StandardCharsets.UTF_8);
        int parsed = motor.indexOf("ExplicitDeductionGrounding.evaluate(entrada)");
        int people = motor.indexOf("explicitDeduction == null) mind().notePeople", parsed);
        int checked = motor.indexOf("String checked = explicitDeduction == null", people);
        assertTrue(parsed >= 0 && people > parsed && checked > people);
        String gate = motor.substring(motor.lastIndexOf("if (!storyTurn", checked), checked);
        assertTrue(gate.contains("!entradaPorVoz && activePhoto == null && creatorSide()"));
        assertTrue(gate.contains("privateAccess()"));
        assertTrue(gate.contains("!mind().journal().isPaused()"));
        int end = motor.indexOf("AvatarMotionProtocol.Result gestureCommand", checked);
        String delivery = motor.substring(checked,end);
        assertTrue(delivery.contains("explicitDeduction.answer()"));
        assertTrue(delivery.contains("if (!closed && isVoiceContextCurrent() && creatorSide()"));
        assertTrue(delivery.contains("privateAccess()"));
        assertTrue(delivery.contains("explicitDeduction != null && salve.core.trace.ExecutionTrace.active()"));
        assertTrue(delivery.contains("deliverResponse(ResponseLimiter.limit(checked"));
        assertFalse(delivery.contains("runCognitiveTurn("));
    }
    @Test public void actualS340UsesLiteralRulesWithoutSynonymGuessing(){
        String q="Ejercicio ficticio de logica: todos los objetos de la clase N son rojos. Ningun objeto de la caja azul es rojo. Puede haber un objeto de la clase N dentro de la caja azul? Razona con esas dos reglas.";
        ExplicitDeductionGrounding.Result p=ExplicitDeductionGrounding.evaluate(q);
        assertNotNull(p);assertEquals(ExplicitDeductionGrounding.Status.REFUTED,p.status);
        assertTrue(p.answer().startsWith("No,"));
        assertTrue(p.answer().contains("rojos"));
        assertTrue(p.answer().contains("caja azul"));
        assertNull(ExplicitDeductionGrounding.evaluate(q.replace("es rojo","es escarlata")));
        assertNull(ExplicitDeductionGrounding.evaluate(q.replace("dentro de la caja azul","dentro de la caja verde")));
    }
}