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

    def test_existing_voice_button_uses_one_shot_direct_ears_before_closing_live_scene(self):
        main=source("presentation/ui/MainActivity.java")
        voice=main.split("btnHablar.setOnClickListener(",1)[1].split("btnEscuchar.setOnClickListener(",1)[0]
        self.assertLess(voice.index("handleLiveObjectLabEars()"),voice.index("closePanels()"))
        self.assertLess(voice.index("handleLiveObjectLabEars()"),voice.index("abrirModoVoz()"))
        self.assertIn("if(stageController.handleLiveObjectLabEars())return;",voice)
        stage=source("presentation/ui/SalveStageController.java")
        entry=stage.split("boolean handleLiveObjectLabEars()",1)[1].split("boolean handleLiveObjectLab(",1)[0]
        self.assertIn("sceneChatOpen()",entry)
        self.assertIn("instanceof ObjectLabCard",entry)
        self.assertIn("openDirectEars()",entry)
        self.assertNotIn("closePanels()",entry)
        # Existing Android final recognized text still enters the ordinary typed/dictated handler;
        # the full conversation loop remains separate outside the live-lab button.
        results=main.split("public void onResults(Bundle results)",1)[1].split("public void onPartialResults",1)[0]
        self.assertIn("procesarMensajeUsuario(escuchado, true)",results)
        full=source("presentation/ui/LiveVoiceSession.java").split("case SUBMIT:",1)[1].split("case WAIT:",1)[0]
        self.assertIn("stage.closePanels()",full)
        self.assertIn("motor.procesarEntradaVoz",full)

    def test_direct_ear_capture_permission_lease_and_confirmation_not_generic_dispatch(self):
        ears=source("presentation/ui/LabDirectEarControls.java")
        click=ears.split("void click(",1)[1].split("private void afterPreparation(",1)[0]
        self.assertLess(click.index("captured==null"),click.index("MapDirectEarBridge.open"))
        self.assertLess(click.index("RECORD_AUDIO"),click.index("MapDirectEarBridge.open"))
        self.assertLess(click.index("audioQuiet(true)"),click.index("MapDirectEarBridge.open"))
        self.assertIn("lease.prepare",click)
        self.assertIn("run.flight.startCapture()",ears)
        self.assertIn("capture.startManual",ears)
        self.assertIn("run.flight.captureReady()",ears)
        self.assertIn("run.flight.startDecode()",ears)
        self.assertIn("run.lease.decode(wav",ears)
        self.assertIn("LabEarCommandAdmission.propose(heard,run.captured,run.lastTouched)",ears)
        self.assertIn("Arrays.fill(wav, (byte)0)",ears)
        finish=ears.split("private void finish(Run run)",1)[1].split("void cancel()",1)[0]
        self.assertLess(finish.index("run.lease.close()"),finish.index("view.propose(proposal)"))
        self.assertIn("MapEarFlight.Terminal.RESULT",finish)
        self.assertIn("run.discarded",finish)
        self.assertIn("if(!visible())",finish)
        self.assertIn("proposal.discard()",finish)
        self.assertIn("Escucha cancelada al perder el primer plano",finish)
        for forbidden in ("SpeechRecognizer.create", "procesarEntrada(", "procesarEntradaVoz(", "appendMessage(", "CloudSync"):
            self.assertNotIn(forbidden,ears)
        card=source("presentation/ui/ObjectLabCard.java")
        self.assertIn("if(modelFlights.get()>0)",card)
        confirmation=card.split("private void confirmEar()",1)[1].split("boolean requestNatural(",1)[0]
        self.assertIn("proposal.confirm(engine.state()",confirmation)
        self.assertIn("submit(++requestGeneration,ready.prepared,false)",confirmation)
        self.assertNotIn("requestNatural(proposal.heard",card)
        self.assertIn("directEars.cancel()",card)
        self.assertIn("directEars.close()",card)
        self.assertIn("Usar frase escuchada",card)
        self.assertNotIn("startActivity(",card)

if __name__=="__main__":
    unittest.main()
