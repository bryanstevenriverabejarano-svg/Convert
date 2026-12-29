import pathlib, unittest

ROOT=pathlib.Path(__file__).resolve().parents[1]
def read(path):
    return (ROOT/path).read_text(encoding="utf-8")

class SocialConversationScopeIntegration(unittest.TestCase):
    def test_chat_and_voice_share_only_context_gate(self):
        src=read("app/src/main/java/salve/core/MotorConversacional.java")
        self.assertIn("recallTurn || (!salve.core.conversation.SocialConversationScope.social(entrada) && reasoningPlan.shouldRetrieveLongTermMemory())",src)
        self.assertIn("RuntimeDiagnosticScope.requested(input) && asksHowSheIs(input)",src)
        self.assertIn("String memory = socialTurn && evidence == null ? \"\"",src)
        self.assertIn("SocialConversationScope.guide(input)",src)
        self.assertIn("TurnFocus.historyForPrompt(input, evidenceHistory)",src)
        self.assertIn("responderGuardadoExplicito",src)
        self.assertIn("encolarConsultaLocal",src)

    def test_active_chess_does_not_consume_ordinary_chat(self):
        src=read("app/src/main/java/salve/core/MotorConversacional.java")
        self.assertIn("jugandoAjedrez && salve.core.conversation.ChessTurnRouting.status(entrada)",src)
        self.assertIn("jugandoAjedrez && salve.core.conversation.ChessTurnRouting.move(entrada)",src)
        self.assertNotIn("if (jugandoAjedrez) {",src)
        self.assertIn("gestorAjedrez.resumenPartida()",src)
        chess=read("app/src/main/java/salve/core/GestorAjedrez.java")
        status=chess.split("public String resumenPartida()",1)[1].split("public String jugarTurno",1)[0]
        self.assertNotIn("historialMovimientos.add",status)
        self.assertNotIn("llm.generate",status)

    def test_structured_system_wrapper_does_not_repeat_static_inventory(self):
        src=read("app/src/main/java/salve/core/SalveLLM.java")
        self.assertIn("CognitivePrompt.isCognitive(decorated)",src)
        self.assertIn("ModelRuntimeInfo.cognitiveContext() : ModelRuntimeInfo.context(modelPath)",src)

    def test_live_prompt_and_tool_recheck_telemetry_scope(self):
        src=read("app/src/main/java/salve/core/MotorConversacional.java")
        self.assertIn("RuntimeDiagnosticScope.requested(input)",src)
        self.assertIn("RuntimeDiagnosticScope.hide(mesaMente.conversationState())",src)
        desk=read("app/src/main/java/salve/core/SelfInspectionDesk.java")
        normal=desk.split("JsonObject conversationState()",1)[1].split("JsonObject cognitiveState()",1)[0]
        self.assertNotIn("DeviceModelMemory.read",normal)
        self.assertIn("pending_action",normal)
        cat=read("app/src/main/java/salve/core/cognition/CognitiveToolCatalog.java")
        self.assertIn("if (RuntimeDiagnosticScope.requested(safeInput))",cat)
        executor=read("app/src/main/java/salve/core/CognitiveToolExecutor.java")
        self.assertIn("!salve.core.cognition.RuntimeDiagnosticScope.requested(input)",executor)
        prompt=read("app/src/main/java/salve/core/cognition/CognitivePrompt.java")
        self.assertIn("SocialConversationPrompt.marked(state) || RuntimeDiagnosticScope.hidden(state)",prompt)

    def test_self_model_retains_identity_not_unrelated_reflections(self):
        src=read("app/src/main/java/salve/core/MindRuntime.java")
        self.assertIn("StringBuilder out = new StringBuilder(head);",src)
        gate=src.split("static boolean includeOwnHistory(",1)[1].split("public String selfModelForPrompt(",1)[0]
        self.assertIn("privateAccess && Interlocutor.asksAboutSelf(input)",gate)
        self.assertIn("!salve.core.conversation.SocialConversationScope.social(input)",gate)
        self.assertIn("|| Interlocutor.asksAutobiographicalIdentity(input)",gate)
        self.assertIn("if (includeOwnHistory(input, privateAccess))",src)
        self.assertIn("!Interlocutor.asksAutobiographicalIdentity(input)",src)
        tests=read("app/src/test/java/salve/core/MindRuntimeSelfModelTest.java")
        self.assertIn("selfHistorySurvivesNaturalIdentityQuestionsButNotOrdinaryGreetings",tests)
        self.assertIn("MindRuntime.includeOwnHistory(q, false)",tests)
        self.assertIn("if (!salve.core.conversation.SocialConversationScope.social(input)) out.append(journal.caution(input));",src)
        self.assertIn("journal.forConversation",src)

if __name__=="__main__":
    unittest.main()
