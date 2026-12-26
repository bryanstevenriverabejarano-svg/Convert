package salve.core.mind;

import static org.junit.Assert.*;
import static java.util.Arrays.asList;
import static salve.core.mind.BeliefEvidence.Match.*;
import org.junit.Test;
import salve.core.memory.MemoryWritePolicy;

public class BeliefEvidenceTest {
    private static final String FULL = "Bryan Steven Pérez López";
    private static final String CLAIM = FULL + " es el creador de Salve.";
    private final MindTestSupport.MemoryStore store = new MindTestSupport.MemoryStore();
    private final MindTestSupport.Clock clock = new MindTestSupport.Clock();
    private final SelfModelJournal journal = MindTestSupport.journal(store, clock);
    private static Episode user(int i, String t) {
        return new Episode("recuerdos:" + i, "[declaracion_usuario] " + t, i);
    }

    @Test public void sameLocalIdWithDifferentContentsCannotMatchBackup() {
        journal.apply(new MindPatch("test").belief("bryan",CLAIM,.7,asList("recuerdos:3")));
        String json = journal.snapshotJson();
        String digest = SelfModelJournal.citationDigest(json, asList(user(3,"Texto")));
        assertNotEquals(digest, SelfModelJournal.citationDigest(json, asList(user(3,"Otro texto"))));
        assertNotEquals(digest, SelfModelJournal.citationDigest(json, asList(new Episode("recuerdos:3","[declaracion_usuario] Texto",4))));
        assertNotEquals(digest, SelfModelJournal.citationDigest(json, asList(new Episode("recuerdos:3","[sintesis_agente] Texto",3))));
    }

    @Test public void twoDeclaredNamesOneProfile() {
        String text = "Mi nombre completo es " + FULL + ". Algunas personas me llaman Bryan y otras Steven. Ambos son mis nombres y se refieren a mí.";
        String saved = MemoryWritePolicy.extractProfileFact(text).getStatement();
        assertEquals(FULL, Interlocutor.extractName(saved));
        Interlocutor.Known k = new Interlocutor.Known(FULL, "recuerdos:9", false, saved);
        assertEquals("Bryan y Steven", k.givenNames);
        assertTrue(Interlocutor.promptLine(k).contains("Bryan y Steven"));
        assertTrue(Interlocutor.answer(k,null,null).contains(FULL));
        assertTrue(Interlocutor.asksWhoUserIs("¿Cuáles son mis dos nombres?"));
        assertTrue(Interlocutor.asksPair(k,"¿Steven y Bryan son la misma persona?"));
        assertTrue(Interlocutor.keepProfile(k,"Me llamo Steven"));
        assertTrue(Interlocutor.keepProfile(k,"Me llamo " + FULL));
        assertNotNull(Interlocutor.pairUpdate(k,"Algunas personas me llaman Steven y otras Bryan."));
        assertNull(Interlocutor.pairUpdate(k,"Me llaman Steven y otras Ana."));
        assertTrue(Interlocutor.shortForm(k,"Steven"));
        assertTrue(Interlocutor.shortForm(k,"Bryan"));
        assertFalse(Interlocutor.shortForm(k,"Rivera"));
        assertNull(Interlocutor.confirmedPair(FULL, "Mi nombre es " + FULL + "."));
        assertNull(Interlocutor.confirmedPair(FULL, "Mi nombre es " + FULL + ". Mi hermano se llama Steven."));
        assertEquals("María y José", Interlocutor.confirmedPair("María José Pérez", "Me llamo María José Pérez. Me llaman José o María."));
        assertEquals("Bryan y Steven", Interlocutor.confirmedPair(FULL, "Mi nombre es " + FULL + " completo. Algunas personas me llaman steven y otra Bryan twngo dos nombres."));
    }

    @Test public void clauseAndSpeakerDetermineTheMeaning() {
        for (String t : asList("Haber soy Bryan tu creador lo sabes no?? No soy un usuario normal",
                "Me refiero sobre mí. No sobrw ti yo soy tu crwadir Bryan steven"))
            assertEquals(t, SUPPORT, BeliefEvidence.classify(CLAIM,user(1,t)));
        for (String t : asList("Hola salve", "Como estas salve?", "Quien eres Salve?", "¿Soy Bryan tu creador?"))
            assertEquals(NEUTRAL, BeliefEvidence.classify(CLAIM,user(1,t)));
        assertEquals(AGAINST, BeliefEvidence.classify(CLAIM,user(1,"No soy tu creador Bryan Steven.")));
        assertEquals(AGAINST, BeliefEvidence.classify(CLAIM,user(1,FULL + " no es el creador de Salve.")));
        assertFalse(Interlocutor.declaresCreator("Yo no soy tu creador"));
        assertFalse(Interlocutor.declaresCreator("Me llamo Ana y no soy tu creador"));
        assertEquals(SUPPORT, BeliefEvidence.classify(CLAIM,user(1,"Bueno sí me llamo Bryan soy tu creador como tu mencionaste")));
        assertEquals(UNCERTAIN, BeliefEvidence.classify("Bryan prefiere explicaciones largas",user(2,"No seas más directa")));
        assertFalse(Interlocutor.declaresCreator("Pedro dijo «soy tu creador»"));
        assertEquals(UNCERTAIN, BeliefEvidence.classify(CLAIM,user(1,"Soy Ana tu creadora")));
        assertEquals(UNCERTAIN, BeliefEvidence.classify(CLAIM,new Episode("recuerdos:1","[sintesis_agente] " + CLAIM,2)));
    }

    @Test public void lexicalOverlapCannotEstablishABiographicalClaim() {
        assertEquals(UNCERTAIN, BeliefEvidence.classify("Bryan compró un ordenador portátil rojo",
                user(11,"Bryan vendió un ordenador portátil azul")));
        assertEquals(UNCERTAIN, BeliefEvidence.classify("Bryan trabaja en un hospital público",
                user(12,"Marta trabaja en un hospital público")));
        assertEquals(UNCERTAIN, BeliefEvidence.classify("Bryan visitó Madrid en octubre",
                user(13,"Bryan visitó Madrid en noviembre")));
        assertEquals(UNCERTAIN, BeliefEvidence.classify("Bryan revisa las facturas los lunes",
                user(14,"Los lunes reviso las facturas de la empresa")));
        assertEquals(UNCERTAIN, BeliefEvidence.classify("Bryan tiene un perro grande",
                user(15,"Supongamos que Bryan tiene un perro grande")));
        assertEquals(NEUTRAL, BeliefEvidence.classify("Bryan tiene un perro grande",
                user(16,"¿Bryan tiene un perro grande?")));
        assertEquals(UNCERTAIN, BeliefEvidence.classify("Bryan tiene un perro grande",
                user(17,"Pedro dijo \"Bryan tiene un perro grande\"")));
    }

    @Test public void literalAndPreviouslyTypedRulesRemainSupported() {
        assertEquals(SUPPORT, BeliefEvidence.classify("Bryan compró un ordenador portátil rojo",
                user(20,"Bryan compró un ordenador portátil rojo.")));
        assertEquals(SUPPORT, BeliefEvidence.classify("Bryan vive en Bilbao",
                user(21,"Vivo en Bilbao")));
        assertEquals(SUPPORT, BeliefEvidence.classify("Bryan trabaja en un hospital público",
                user(22,"Trabajo en un hospital público")));
        assertEquals(SUPPORT, BeliefEvidence.classify("Bryan prefiere respuestas cortas",
                user(23,"Prefiero que me respondas corto")));
        assertEquals(AGAINST, BeliefEvidence.classify("Bryan tiene un perro grande",
                user(24,"Bryan no tiene un perro grande")));
        assertEquals(UNCERTAIN, BeliefEvidence.classify("Bryan compró un ordenador portátil rojo",
                new Episode("recuerdos:25","[sintesis_agente] Bryan compró un ordenador portátil rojo",25)));
    }

    @Test public void uncertainCitationsDoNotBecomeBeliefsOrRewriteDisputedMemory() {
        MindTestSupport.ScriptedGenerator model = new MindTestSupport.ScriptedGenerator();
        model.then("{\"beliefs\":[{\"about\":\"bryan\",\"statement\":\"Bryan compró un ordenador portátil rojo\",\"sources\":[\"recuerdos:30\"]},"
                + "{\"about\":\"bryan\",\"statement\":\"Bryan vive en Bilbao\",\"sources\":[\"recuerdos:31\"]}]}");
        new DreamCycle(journal, model).run(asList(user(30,"Bryan vendió un ordenador portátil azul"),user(31,"Vivo en Bilbao")),()->false);
        assertEquals(1,journal.beliefs().size());
        assertEquals("Bryan vive en Bilbao",journal.beliefs().get(0).statement);

        journal.apply(new MindPatch("test").belief("bryan","Bryan trabaja en un hospital público",.6,asList("recuerdos:40")));
        String id = journal.beliefs().stream().filter(b -> b.statement.contains("hospital")).findFirst().get().id;
        journal.apply(new MindPatch("test").contradiction(id,asList("recuerdos:41"),"pendiente"));
        long version = journal.version();
        // La auditoría no debe borrar ni cambiar los enlaces si las pruebas son ambiguas.
        journal.auditDisputes(asList(user(40,"Marta trabaja en un hospital público"),user(41,"Bryan trabaja en una clínica privada")));
        assertEquals(version,journal.version());
        assertTrue(journal.referencedSources().contains("recuerdos:40"));
        assertTrue(journal.referencedSources().contains("recuerdos:41"));
    }

    @Test public void repairsLegacyLinksOnlyWhenCompleteAndOnlyOnce() {
        journal.apply(new MindPatch("test").belief("bryan",CLAIM,.7,asList("recuerdos:3","recuerdos:4")));
        journal.apply(new MindPatch("test").contradiction("b1",asList("recuerdos:40","recuerdos:76"),""));
        long version = journal.version();
        Episode greeting = user(3,"Hola salve");
        journal.auditDisputes(asList(greeting));
        assertEquals(version, journal.version());
        java.util.List<Episode> data = asList(greeting,user(4,"Como estas salve?"),
                user(40,"No sobrw ti yo soy tu crwadir Bryan steven"),user(76,"Soy Bryan tu creador lo sabes no?? No soy un usuario normal"));
        journal.auditDisputes(data);
        journal.auditDisputes(data);
        assertEquals(version+1,journal.version());
        SelfModel.Belief b = MindTestSupport.journal(store,clock).beliefs().get(0);
        assertEquals(asList("recuerdos:40","recuerdos:76"),b.sources);
        assertTrue(b.contradictions.isEmpty());
        assertFalse(journal.snapshotJson().contains("Hola salve"));
    }

    @Test public void unsupportedDerivedClaimStopsBeingUsed() {
        journal.apply(new MindPatch("test").belief("salve","Salve es una entidad",.6,asList("b8","recuerdos:27")));
        journal.apply(new MindPatch("test").contradiction("b1",asList("recuerdos:62"),""));
        journal.auditDisputes(asList(user(27,"Quien eres Salve?"),user(62,"Y quw funcionws o hwrramientes pisees?")));
        assertTrue(journal.beliefs().isEmpty());
        assertFalse(journal.render(900).contains("entidad"));
        assertTrue(journal.referencedSources().contains("recuerdos:27"));
        journal.forgetSources(java.util.Collections.singleton("recuerdos:27"));
        assertFalse(journal.snapshotJson().contains("entidad"));
    }

    @Test public void modelCannotPenalizeAnAffirmationOrLearnFromGreeting() {
        journal.apply(new MindPatch("test").belief("bryan",CLAIM,.6,asList("recuerdos:1")));
        MindTestSupport.ScriptedGenerator model = new MindTestSupport.ScriptedGenerator();
        model.then("{\"beliefs\":[{\"about\":\"bryan\",\"statement\":\"Bryan tiene hijos\",\"sources\":[\"recuerdos:3\"]}],"
            + "\"contradictions\":[{\"beliefId\":\"b1\",\"sources\":[\"recuerdos:76\"],\"note\":\"negación\"}]}");
        new DreamCycle(journal, model).run(asList(user(3,"Hola Salve"),user(76,"Soy Bryan tu creador. No soy un usuario normal")),()->false);
        assertEquals(1,journal.beliefs().size());
        assertEquals(.6,journal.beliefs().get(0).confidence,.001);
        assertEquals(0,journal.metrics().contradictionsFound);
    }
}
