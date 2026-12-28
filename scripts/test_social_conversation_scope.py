import pathlib, unittest

ROOT=pathlib.Path(__file__).resolve().parents[1]
def read(path):
    return (ROOT/path).read_text(encoding="utf-8")

class SocialConversationScopeIntegration(unittest.TestCase):
    def test_chat_and_voice_share_only_context_gate(self):
        src=read("app/src/main/java/salve/core/MotorConversacional.java")
        self.assertIn("recallTurn || (!salve.core.conversation.SocialConversationScope.social(entrada) && reasoningPlan.shouldRetrieveLongTermMemory())",src)
        self.assertIn("SocialConversationScope.diagnosticsRequested(input) && asksHowSheIs(input)",src)
        self.assertIn("String memory = socialTurn && evidence == null ? \"\"",src)
        self.assertIn("SocialConversationScope.guide(input)",src)
        self.assertIn("TurnFocus.historyForPrompt(input, evidenceHistory)",src)
        self.assertIn("responderGuardadoExplicito",src)
        self.assertIn("encolarConsultaLocal",src)

    def test_self_model_retains_identity_not_unrelated_reflections(self):
        src=read("app/src/main/java/salve/core/MindRuntime.java")
        self.assertIn("StringBuilder out = new StringBuilder(head);",src)
        self.assertIn("Interlocutor.asksAboutSelf(input) && !salve.core.conversation.SocialConversationScope.social(input)",src)
        self.assertIn("if (!salve.core.conversation.SocialConversationScope.social(input)) out.append(journal.caution(input));",src)
        self.assertIn("journal.forConversation",src)

if __name__=="__main__":
    unittest.main()
