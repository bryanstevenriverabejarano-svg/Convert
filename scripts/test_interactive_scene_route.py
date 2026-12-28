import pathlib
import unittest

ROOT=pathlib.Path(__file__).resolve().parents[1]
def source(path):
    return (ROOT / "app/src/main/java/salve" / path).read_text(encoding="utf-8")

class InteractiveSceneRouteTest(unittest.TestCase):
    def test_explicit_route_bypasses_ordinary_chat_and_memory(self):
        main=source("presentation/ui/MainActivity.java")
        route=main.split("private void procesarMensajeUsuario(",1)[1]
        self.assertLess(route.index("CoverScene.requested"),route.index("LocalMemoryInspection.handles"))
        self.assertLess(route.index("CoverScene.requested"),route.index("stageController.appendMessage"))
        motor=source("core/MotorConversacional.java")
        marker=motor.index("Invalid scene requests also fail closed")
        self.assertLess(marker,motor.index("LocalMemoryInspection.parse",marker))
        isolated=motor.split("public void previewInteractiveScene(",1)[1].split("final IsolatedReportDesk",1)[0]
        self.assertIn("generateResidentSceneText",isolated)
        self.assertNotIn("generateResidentPublicHtmlPreview",isolated)
        gguf=source("core/GgufLlm.java")
        scene=gguf.split("static synchronized String generateIsolatedSceneText(",1)[1].split("public static synchronized boolean isInitialized()",1)[0]
        html=gguf.split("static synchronized String generateIsolatedPublicText(",1)[1].split("static synchronized String generateIsolatedSceneText(",1)[0]
        self.assertIn("HTML estático válido",html)
        self.assertNotIn("HTML estático",scene)
        self.assertIn("especificación tipada",scene)
        self.assertIn("grammar.getBytes",scene)
        self.assertIn("releaseCache()",scene)
        llm=source("core/SalveLLM.java")
        admission=llm.split("synchronized CoverScene.ModelOutput generateResidentSceneText(",1)[1].split("private boolean publicPreviewCool()",1)[0]
        for status in ("MODEL_NOT_RESIDENT", "MODEL_UNVERIFIED", "HOT", "LOW_MEMORY", "PERSONAL_ADAPTER", "TIMED_OUT"):
            self.assertIn(status,admission)
        for forbidden in ("generateResult(", "initEngineIfNeeded(", "enqueueFallback(", "activateDownloadedModel("):
            self.assertNotIn(forbidden,admission)
        for forbidden in ("generateResult(", "deliverResponse(", "procesarEntrada(", "appendMessage(", "CloudSync"):
            self.assertNotIn(forbidden,isolated)

    def test_scene_not_appended_to_persisted_messages_and_closed(self):
        stage=source("presentation/ui/SalveStageController.java")
        methods=stage.split("boolean sceneChatOpen()",1)[1].split("private void renderMessages()",1)[0]
        self.assertNotIn("appendMessage(",methods)
        self.assertNotIn("messages.add",methods)
        self.assertIn("closeTemporaryScene()",stage.split("void closePanels()",1)[1].split("private void hideKeyboard()",1)[0])
        main=source("presentation/ui/MainActivity.java")
        self.assertIn("closeScenePractice()",main.split("protected void onPause()",1)[1].split("closeGuestHtmlPractice()",1)[0])
        save=stage.split("void save(Bundle state)",1)[1]
        self.assertNotIn("temporaryScene",save)

if __name__=="__main__":
    unittest.main()
