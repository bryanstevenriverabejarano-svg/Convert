import pathlib
import unittest

ROOT=pathlib.Path(__file__).resolve().parents[1]
def source(path):
    return (ROOT / "app/src/main/java/salve" / path).read_text(encoding="utf-8")

class ObjectLabRouteTest(unittest.TestCase):
    def test_explicit_lab_bypasses_normal_chat(self):
        main=source("presentation/ui/MainActivity.java")
        route=main.split("private void procesarMensajeUsuario(",1)[1]
        self.assertLess(route.index("ObjectLabModel.requested"),route.index("LocalMemoryInspection.handles"))
        self.assertLess(route.index("ObjectLabModel.requested"),route.index("stageController.appendMessage"))
        motor=source("core/MotorConversacional.java")
        marker=motor.index("Invalid scene requests also fail closed")
        self.assertLess(motor.index("ObjectLabModel.requested",marker),motor.index("LocalMemoryInspection.parse",marker))
        isolated=motor.split("public void previewObjectLab(",1)[1].split("final IsolatedReportDesk",1)[0]
        self.assertIn("generateResidentSceneText",isolated)
        self.assertNotIn("generateResidentPublicHtmlPreview",isolated)
        for forbidden in ("generateResult(", "deliverResponse(", "procesarEntrada(", "appendMessage(", "CloudSync"):
            self.assertNotIn(forbidden,isolated)

    def test_only_visible_explicit_owner_copy_and_no_persistence(self):
        main=source("presentation/ui/MainActivity.java")
        importer=main.split("void startImportedObjectLab(",1)[1].split("private void procesarMensajeUsuario(",1)[0]
        self.assertLess(importer.index("memoryVerificationStamp"),importer.index("selected.strokes"))
        self.assertIn("Asset.importDrawing",importer)
        self.assertIn("selected.isSelfPortrait()",importer)
        self.assertNotIn("previewObjectLab(",importer)
        stage=source("presentation/ui/SalveStageController.java")
        confirmation=stage.split("private boolean confirmDrawingLab(",1)[1].split("private void openDrawingViewer(",1)[0]
        self.assertIn("setPositiveButton",confirmation)
        self.assertIn("view.isAttachedToWindow()",confirmation)
        self.assertIn("isolatedPdfProof()!=proof",confirmation)
        self.assertNotIn("temporaryScene",stage.split("void save(Bundle state)",1)[1])
        card=source("presentation/ui/ObjectLabCard.java")
        self.assertIn("engine.touch(revision",card)
        self.assertIn("engine.close();assets.clear()",card)
        for forbidden in ("java.io.File", "WebView", "CloudSync", "appendMessage("):
            self.assertNotIn(forbidden,card)

    def test_live_natural_turn_preserves_scene_and_checks_revision(self):
        main=source("presentation/ui/MainActivity.java")
        route=main.split("private void procesarMensajeUsuario(",1)[1]
        self.assertLess(route.index("handleLiveObjectLab(limpio)"),route.index("closeScenePractice()"))
        self.assertLess(route.index("handleLiveObjectLab(limpio)"),route.index("stageController.appendMessage"))
        card=source("presentation/ui/ObjectLabCard.java")
        self.assertIn("engine.applyModel(prepared.revision",card)
        self.assertIn("Outcome.STALE&&!replanned",card)
        self.assertIn("ObjectLabActionModel.reprepare(prepared,engine.state())",card)
        self.assertIn("requestGeneration!=token",card)
        self.assertIn("compareAndSet(false,true)",card)
        self.assertNotIn("new EditText",card)
        self.assertNotIn("Aplicar orden local",card)
        motor=source("core/MotorConversacional.java")
        isolated=motor.split("public void previewObjectLabAction(",1)[1].split("final IsolatedReportDesk",1)[0]
        self.assertIn("generateResidentSceneText",isolated)
        for forbidden in ("generateResult(", "deliverResponse(", "procesarEntrada(", "appendMessage(", "CloudSync"):
            self.assertNotIn(forbidden,isolated)

if __name__=="__main__":
    unittest.main()
