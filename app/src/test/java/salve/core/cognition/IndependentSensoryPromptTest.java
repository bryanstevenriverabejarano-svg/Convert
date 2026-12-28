package salve.core.cognition;

import org.junit.Test;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import salve.core.conversation.ChatMessage;
import static org.junit.Assert.*;

public class IndependentSensoryPromptTest {
    private static final String REQUEST = "Otro ejercicio ficticio: una fotografía muestra una olla con vapor. ¿Podemos saber su temperatura exacta solo por la foto? ¿Cómo comprobarla sin tocarla? Responde en dos frases.";
    private static final String PRIOR = "Una fotografía muestra una taza con vapor. ¿Podemos saber su temperatura exacta solo por la foto?";
    private static final String STALE = "La taza parece caliente por el vapor, de modo que está a una temperatura alta. La temperatura es un indicador de su estado.";
    private static final String SELF = "Identidad ficticia de prueba. " + repeat("Información personal sintética. ", 50);
    private static final String MEMORY = "Recuerdo de prueba de taza: " + STALE + ". " + repeat("Datos de ejemplo no relevantes. ", 80);
    private static final String CONTEXT = "Tarea anterior: " + PRIOR + ". Respuesta anterior: " + STALE + ". " + repeat("Contexto auxiliar actual y continuidad. ", 100);

    private static String repeat(String value, int times) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < times; i++) text.append(value);
        return text.toString();
    }

    private JsonObject prompt(String request, boolean selected, String context, int budget, List<ChatMessage> history) {
        JsonObject state = new JsonObject();
        state.addProperty("phase", "ready");
        state.addProperty("origin", "synthetic");
        state.addProperty("other_state", repeat("x", 220));
        String built = CognitivePrompt.build("", request, state, SELF, MEMORY, context, history,
                Collections.emptyMap(), new JsonArray(), false, 2, budget, selected);
        assertTrue(built.length() <= budget);
        assertTrue(built.contains("SYSTEM_STATE:"));
        assertTrue(built.contains("synthetic"));
        return JsonParser.parseString(built.substring(built.lastIndexOf('\n') + 1)).getAsJsonObject();
    }

    private List<ChatMessage> history(String request) {
        return Arrays.asList(new ChatMessage(ChatMessage.Role.USER, PRIOR, 1),
                new ChatMessage(ChatMessage.Role.ASSISTANT, STALE, 2),
                new ChatMessage(ChatMessage.Role.USER, request, 3));
    }

    @Test public void actualBudgetAblationRemovesOnlyUnrelatedPromptCopies() {
        assertTrue(SensoryEvidenceFocus.independentExercise(REQUEST));
        List<ChatMessage> history = history(REQUEST);
        for (int cap : new int[]{3200,6000,10500}) {
            JsonObject baseline = prompt(REQUEST, false, CONTEXT, cap, history);
            JsonObject isolated = prompt(REQUEST, true, CONTEXT, cap, history);
            assertTrue(baseline.getAsJsonArray("HISTORY").toString().contains(STALE));
            assertTrue(baseline.get("MEMORY_CONTEXT").getAsString().length() > 0);
            assertEquals(REQUEST, isolated.get("USER_INPUT").getAsString());
            assertEquals(0, isolated.getAsJsonArray("HISTORY").size());
            assertEquals("", isolated.get("MEMORY_CONTEXT").getAsString());
            assertEquals("", isolated.get("CONTEXT").getAsString());
            assertFalse(isolated.has("SELF_MODEL"));
            JsonObject task = isolated.getAsJsonObject("TASK_STATE");
            assertTrue(task.has("source_scope"));
            assertTrue(task.has("epistemic_focus"));
            assertTrue(task.has("response_format"));
            assertFalse(task.has("required_action"));
            assertEquals(0, isolated.getAsJsonObject("TOOL_CATALOG").size());
            assertFalse(isolated.toString().contains(STALE));
        }
        // The original immutable snapshot is unchanged.
        assertEquals(3, history.size());
        assertEquals(STALE, history.get(1).getContent());
    }

    @Test public void onlyExplicitIndependentExercisesTransferAcrossSources() {
        for (String request : new String[]{
                REQUEST,
                "Ejercicio ficticio independiente: con solo una grabación sonora de una habitación, ¿puedes determinar el color de la pared?",
                "Cambiemos de tema: con únicamente una transcripción de una charla, ¿puedes conocer el timbre de la voz?",
                "Otro ejemplo ficticio independiente: con un vídeo sin audio de un ave, ¿puedes comprobar el sonido que hace?"
        }) assertTrue(request, SensoryEvidenceFocus.independentExercise(request));
    }

    @Test public void ordinaryFollowupsIdentityAndToolsAreNotIsolated() {
        for (String request : new String[]{
                REQUEST.substring("Otro ejercicio ficticio: ".length()),
                "En ese ejercicio, roja y escarlata son dos palabras diferentes. Si no tenemos una regla que las relacione, podemos afirmar que un objeto rojo es necesariamente escarlata? Responde en una frase.",
                "La ruta A tardo 4,5 min y la ruta B tardo 6 min. No medimos el viento. Que conclusion es segura?",
                "Otro ejercicio ficticio independiente: en ese ejercicio, una foto muestra una taza. Puedes saber su temperatura solo por la foto?",
                "Otro experimento ficticio independiente: acertamos cuatro de cinco figuras. Que datos publicarias? Prepara un PDF.",
                "Siguiendo con esas cajas anteriores, ¿puedes deducir la temperatura solo por una foto?",
                "Otro ejercicio ficticio: recuerda lo que dijiste de la taza. ¿Puedes saber el olor solo por la foto?",
                "Otro ejercicio ficticio: busca en internet si se puede saber el olor solo por la foto.",
                "Cambiemos de tema: ¿quién soy? ¿Puedes saber el olor solo por la foto?",
                "Ejercicio ficticio independiente: en una foto de cámara térmica, ¿puedes saber la temperatura?",
                "Otro ejercicio ficticio: ¡inventa una historia sobre una foto!"
        }) {
            assertFalse(request, SensoryEvidenceFocus.independentExercise(request));
            assertFalse(prompt(request, true, CONTEXT, 10500, history(request))
                    .getAsJsonObject("TASK_STATE").has("source_scope"));
        }
    }

    @Test public void existingReviewCanRecheckWithoutCopyingOldContent() {
        String built = CognitivePrompt.build("", REQUEST, new JsonObject(), SELF, MEMORY,
                CONTEXT, history(REQUEST), Collections.emptyMap(), new JsonArray(),
                false, 2, 3200, true, true);
        assertTrue(CognitivePrompt.includesIndependentSensoryScope(built));
        JsonObject data = JsonParser.parseString(built.substring(built.lastIndexOf('\n') + 1)).getAsJsonObject();
        assertTrue(data.getAsJsonObject("TASK_STATE").has("source_recheck"));
        assertTrue(data.getAsJsonObject("TASK_STATE").has("epistemic_focus"));
        assertEquals(REQUEST, data.get("USER_INPUT").getAsString());
        assertFalse(data.toString().contains(STALE));
        assertFalse(CognitivePrompt.includesIndependentSensoryScope("not a prompt"));
    }
    @Test public void controllerCanExcludeRealAttachmentAndStoryContext() {
        JsonObject controllerExcluded = prompt(REQUEST, false, CONTEXT, 10500, history(REQUEST));
        assertFalse(controllerExcluded.getAsJsonObject("TASK_STATE").has("source_scope"));
        assertFalse(controllerExcluded.getAsJsonArray("HISTORY").isEmpty());
        JsonObject story = prompt(REQUEST, true, "MODO_HISTORIA (activo) " + CONTEXT, 10500, history(REQUEST));
        assertFalse(story.getAsJsonObject("TASK_STATE").has("source_scope"));
    }
    @Test public void independentMeasuredExperimentPreservesLiteralDataWithoutReusingOldCase() {
        String q = "Otro experimento ficticio independiente: un clasificador nuevo acierta cuatro de cinco figuras que nunca habia visto. Que datos publicarias en un informe breve para que otras personas puedan evaluar el resultado?";
        assertTrue(SensoryEvidenceFocus.independentExercise(q));
        for (int cap : new int[]{3200,6000,10500}) {
            JsonObject baseline = prompt(q, false, CONTEXT, cap, history(q));
            JsonObject isolated = prompt(q, true, CONTEXT, cap, history(q));
            assertTrue(baseline.getAsJsonArray("HISTORY").toString().contains(STALE));
            assertEquals(q, isolated.get("USER_INPUT").getAsString());
            assertEquals(0, isolated.getAsJsonArray("HISTORY").size());
            assertEquals("", isolated.get("MEMORY_CONTEXT").getAsString());
            assertFalse(isolated.toString().contains(STALE));
            assertTrue(isolated.getAsJsonObject("TASK_STATE").has("source_scope"));
        }
        assertTrue(SensoryEvidenceFocus.independentExercise("Experimento ficticio independiente: se midieron 8 de 12 muestras. Que puedes concluir?"));
        assertTrue(SensoryEvidenceFocus.independentExercise("Caso ficticio independiente: la planta crecio 3 cm. Que controles incluirias?"));
        for (String request : new String[]{
                "Un clasificador acierta cuatro de cinco figuras. Que datos publicarias?",
                "Otro experimento ficticio independiente: un clasificador acierta. Que datos publicarias?",
                "Otro experimento ficticio independiente: recuerda el caso anterior, acertamos cuatro de cinco. Que datos publicarias?",
                "Otro experimento ficticio independiente: acertamos cuatro de cinco. Que datos publicarias? Envia el informe.",
                "Otro experimento ficticio independiente: mi historial indica que acertamos cuatro de cinco. Que datos publicarias?",
                "Otro experimento ficticio independiente: acertamos cuatro de cinco. Que datos publicarias? Crea un PDF.",
                "Otro experimento ficticio independiente: inventa una historia sobre cuatro de cinco personajes. Que datos publicarias?"
        }) assertFalse(request, SensoryEvidenceFocus.independentExercise(request));
    }
    @Test public void actualNewTeachingExampleIsolatesEarlierExamplesWithoutDeletingHistory() {
        String q = "Salve, sin hablar de los ejemplos anteriores, como explicarias a una persona la diferencia entre observar algo y proponer una hipotesis? Usa un ejemplo sencillo de la vida diaria.";
        assertTrue(SensoryEvidenceFocus.independentExercise(q));
        assertTrue(SensoryEvidenceFocus.independentExercise("Sin repetir los ejemplos anteriores, explica la diferencia entre velocidad media y aceleracion? Da un ejemplo cotidiano."));
        for (int cap : new int[]{3200,6000,10500}) {
            JsonObject baseline=prompt(q,false,CONTEXT,cap,history(q));
            JsonObject isolated=prompt(q,true,CONTEXT,cap,history(q));
            assertTrue(baseline.getAsJsonArray("HISTORY").toString().contains(STALE));
            assertEquals(q,isolated.get("USER_INPUT").getAsString());
            assertEquals(0,isolated.getAsJsonArray("HISTORY").size());
            assertEquals("",isolated.get("MEMORY_CONTEXT").getAsString());
            assertTrue(isolated.getAsJsonObject("TASK_STATE").get("source_scope").getAsString().contains("ejemplo cotidiano nuevo"));
            assertFalse(isolated.toString().contains(STALE));
        }
        for(String request:new String[]{
                q.substring(q.indexOf("como explicarias")),
                "Sin hablar de los ejemplos anteriores, sabes quien soy?",
                "Sin repetir los ejemplos anteriores, explica la diferencia entre esto y aquello? Usa un ejemplo cotidiano.",
                "Sin hablar de los ejemplos anteriores, explica la diferencia entre observar algo y una hipotesis? Usa un ejemplo sencillo. Envia el resultado.",
                "Sin hablar de los ejemplos anteriores, explica la diferencia entre mi trabajo y mi vida? Usa un ejemplo sencillo.",
                "Sin hablar de los ejemplos anteriores, explica la diferencia entre aquella idea y esta otra? Usa un ejemplo sencillo.",
                "Sin hablar del pasado, explica la diferencia entre observar algo y una hipotesis? Usa un ejemplo sencillo."
        }) assertFalse(request,SensoryEvidenceFocus.independentExercise(request));
    }
    @Test public void isolationPreservesOperationalRoleWithoutCopyingPersonalNamesOrCore() {
        JsonObject state=new JsonObject();state.addProperty("phase","ready");
        JsonObject participant=new JsonObject();participant.addProperty("role","LOCAL_OWNER_SESSION");
        participant.addProperty("declared_alias","syntheticAlias");participant.addProperty("configured_creator","syntheticCreator");
        participant.addProperty("address_rule","syntheticCreator syntheticAlias");state.add("TURN_PARTICIPANT",participant);
        String built=CognitivePrompt.build("private core sample",REQUEST,state,SELF,MEMORY,CONTEXT,history(REQUEST),
                Collections.emptyMap(),new JsonArray(),false,2,10500,true);
        assertTrue(built.contains("LOCAL_OWNER_SESSION"));
        assertTrue(built.contains("ready"));
        assertTrue(built.contains("no concede permisos"));
        assertFalse(built.contains("syntheticAlias"));assertFalse(built.contains("syntheticCreator"));
        assertFalse(built.contains("private core sample"));
        assertTrue(participant.has("declared_alias"));assertTrue(participant.has("configured_creator"));
    }
    @Test public void actualMotorGateExcludesVoicePhotoStoryActionsAndRecall() throws Exception {
        java.nio.file.Path source=java.nio.file.Paths.get("src/main/java/salve/core/MotorConversacional.java");
        if(!java.nio.file.Files.exists(source))
            source=java.nio.file.Paths.get("app/src/main/java/salve/core/MotorConversacional.java");
        String motor=new String(java.nio.file.Files.readAllBytes(source),java.nio.charset.StandardCharsets.UTF_8);
        int recallGate=motor.indexOf("final boolean independentEvidenceExercise =");
        int recall=motor.indexOf("final boolean recallTurn =",recallGate);
        int mainGate=motor.indexOf("final boolean literalSensoryExercise =",recall);
        assertTrue(recallGate>=0&&recall>recallGate&&mainGate>recall);
        // Typed artifact routes must still short-circuit before the new
        // general conversation gate, especially the #666 isolated PDF path.
        for(String route:new String[]{"IsolatedReportDraft.handles(entrada)",
                "HtmlGuestPreview.requested(entrada)","WordWorkshop.route(","ExcelWorkshop.route(",
                "mesaHtml.propose(htmlBrief","SelfReport.accessDenial("}) {
            int handler=motor.indexOf(route);
            assertTrue(route,handler>=0&&handler<recallGate);
        }
        String readGate=motor.substring(recallGate,recall);
        assertTrue(readGate.contains("!storyTurn && !entradaPorVoz && activePhoto == null"));
        assertTrue(readGate.contains("resumenAccion == null && !evidenceRequested"));
        int tools=motor.indexOf("final Map<String, CognitiveTurn.Tool> tools =",mainGate);
        String gate=motor.substring(mainGate,tools);
        for(String condition:new String[]{"!voice","requiredAction == null","evidence == null","action == null",
                "!photoAnalysis","activePhoto == null","historyOverride == null","toolOverride == null","MODO_HISTORIA (activo)"})
            assertTrue(condition,gate.contains(condition));
        assertTrue(motor.contains("literalExercise || literalSensoryExercise"));
        assertTrue(motor.contains("literalSensoryExercise ? \"\" : mesaMente.cognitiveCore()"));
        assertTrue(motor.contains("literalSensoryExercise ? \"\" : mind().selfModelForPrompt"));
    }
    @Test public void actualIndependentMeasuredRouteAbbreviationSelectsScopeButOrdinaryCasesDoNot() {
        String q="Otro experimento ficticio independiente: la ruta C tardo 12 min y la ruta D tardo 9 min. No controlamos el viento. Que conclusion es segura y que conclusion no? Dos frases.";
        assertTrue(SensoryEvidenceFocus.independentExercise(q));
        JsonObject isolated=prompt(q,true,CONTEXT,6000,history(q));
        assertEquals(q,isolated.get("USER_INPUT").getAsString());
        assertTrue(isolated.getAsJsonObject("TASK_STATE").has("source_scope"));
        assertTrue(isolated.getAsJsonArray("HISTORY").isEmpty());
        assertEquals("",isolated.get("MEMORY_CONTEXT").getAsString());
        assertFalse(SensoryEvidenceFocus.independentExercise(q.substring(q.indexOf("la ruta"))));
        assertFalse(SensoryEvidenceFocus.independentExercise("En ese ejercicio, roja y escarlata son dos palabras diferentes. Si no tenemos una regla que las relacione, podemos afirmar que un objeto rojo es necesariamente escarlata? Responde en una frase."));
        assertFalse(SensoryEvidenceFocus.independentExercise(q.replace("12 min","doce").replace("9 min","nueve")));
        assertFalse(SensoryEvidenceFocus.independentExercise(q+" Abre Maps."));
    }
}