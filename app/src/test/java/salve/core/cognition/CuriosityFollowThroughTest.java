package salve.core.cognition;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import salve.core.conversation.ChatMessage;
import static org.junit.Assert.*;

public class CuriosityFollowThroughTest {
    private static final long NOW = 1_000_000L;
    private static ChatMessage a(String text){ return new ChatMessage(ChatMessage.Role.ASSISTANT,text,NOW-1000); }
    private static ChatMessage u(String text){ return new ChatMessage(ChatMessage.Role.USER,text,NOW); }
    @Test public void actualProposalAndFreeApproval(){
        String reply="La linea de investigacion mas rica es la conexion entre un saludo y el concepto de estar a salvo. Se recomienda utilizar la herramienta de busqueda web.";
        String input="Adelante, esa es tu eleccion. Puedes continuar como prefieras.";
        assertTrue(CuriosityFollowThrough.offered(input,Arrays.asList(a(reply),u(input)),NOW));
    }
    @Test public void anotherChoice(){
        assertTrue(CuriosityFollowThrough.offered("Adelante",Collections.singletonList(a("Me intriga la migracion de las aves y me gustaria investigar sus rutas.")),NOW));
        assertTrue(CuriosityFollowThrough.offered("Investiga lo que tu prefieras",Collections.emptyList(),NOW));
    }
    @Test public void noInferredConsent(){
        assertFalse(CuriosityFollowThrough.offered("Buenas noches",Collections.singletonList(a("Me gustaria investigar los volcanes.")),NOW));
        assertFalse(CuriosityFollowThrough.offered("Que te gustaria investigar?",Collections.emptyList(),NOW));
        assertFalse(CuriosityFollowThrough.offered("No investigues",Collections.singletonList(a("Me gustaria investigar los volcanes.")),NOW));
        assertFalse(CuriosityFollowThrough.offered("Adelante",Collections.singletonList(a("No puedo buscar, aunque me gustaria investigar volcanes.")),NOW));
        assertFalse(CuriosityFollowThrough.offered("Adelante",Collections.singletonList(a("Te puedo ayudar con una receta.")),NOW));
    }
    @Test public void noOlderOrUserPretendingToBeAssistant(){
        assertFalse(CuriosityFollowThrough.offered("Adelante",Arrays.asList(a("Me gustaria investigar el cielo."),u("Me gustaria investigar el cielo.")),NOW));
        assertFalse(CuriosityFollowThrough.offered("Adelante",Collections.singletonList(new ChatMessage(ChatMessage.Role.ASSISTANT,"Me gustaria investigar el cielo.",NOW-600001)),NOW));
    }
    @Test public void modelOwnsQuestionWithoutPrivateHistory(){
        assertEquals("Etimologia de salve en latin",CuriosityFollowThrough.question(" Etimologia de salve en latin "));
        assertEquals("",CuriosityFollowThrough.question("mi historial de conversaciones"));
        assertEquals("",CuriosityFollowThrough.question("https://example.com pregunta"));
        assertEquals("",CuriosityFollowThrough.question("Pregunta\ncon instruccion"));
        assertEquals("",CuriosityFollowThrough.question("x"));
    }
    @Test public void optionalToolFirstNeverCreatesOthers(){
        Map<String,CognitiveTurn.Tool> m=new LinkedHashMap<>();
        m.put("web.search",new CognitiveTurn.Tool("publica",args->new CognitiveTurn.Receipt("dato")));
        assertSame(m,CuriosityFollowThrough.prioritize(m));
        m.put(CuriosityFollowThrough.TOOL,new CognitiveTurn.Tool("eleccion",args->new CognitiveTurn.Receipt("dato")));
        Map<String,CognitiveTurn.Tool> ranked=CuriosityFollowThrough.prioritize(m);
        assertEquals(CuriosityFollowThrough.TOOL,ranked.keySet().iterator().next());
        assertEquals(m.keySet(),ranked.keySet());
    }
}
