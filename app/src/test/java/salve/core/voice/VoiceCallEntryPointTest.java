package salve.core.voice;

import org.junit.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

/** Source-level route regression alongside the pure lease and PCM delivery tests.
 * No recognizer, audio service or microphone is opened on the test host. */
public class VoiceCallEntryPointTest {
    private static String source(String name)throws Exception{
        Path p=Paths.get("src/main/java",name);
        if(!Files.exists(p))p=Paths.get("app/src/main/java",name);
        return new String(Files.readAllBytes(p),StandardCharsets.UTF_8);
    }
    @Test public void actualAvatarAndSpeakButtonAreExplicitButWakeLaunchIsNot()throws Exception{
        String activity=source("salve/presentation/ui/MainActivity.java");
        String stage=source("salve/presentation/ui/SalveStageController.java");
        assertTrue(stage.contains("activity.findViewById(R.id.btnHablar).performClick()"));
        assertTrue(activity.contains("btnHablar.setOnClickListener(v -> { stageController.closePanels(); abrirModoVoz(); })"));
        assertTrue(activity.contains("private void abrirModoVoz() { abrirModoVoz(true); }"));
        assertTrue(activity.contains("liveVoiceSession.setExplicitCall(explicitCall)"));
        assertTrue(activity.contains("if (activityResumed) abrirModoVoz(false)"));
        assertTrue(activity.contains("pendingLiveVoiceExplicit=false; pendingLiveVoiceStart=true"));
        assertTrue(activity.contains("abrirModoVoz(pendingLiveVoiceExplicit)"));
        // Dictation is a different explicitly named user entry and is not the Gemma call route.
        assertTrue(activity.contains("private void iniciarEscucha()"));
    }
    @Test public void actualConversationUsesBorrowedLeaseAndPinnedAudioModelNotAutomaticDictation()throws Exception{
        String voice=source("salve/presentation/ui/LiveVoiceSession.java");
        String ear=source("salve/devices/EarCapture.java");
        assertTrue(voice.contains("if(!explicitCall || communication!=null)return true"));
        assertTrue(voice.contains("capture.startConversation(listener,activity,communication)"));
        assertTrue(voice.contains("motor.hearPrepared(wav,request"));
        assertTrue(voice.contains("motor.procesarEntradaVoz(step.text"));
        assertTrue(voice.contains("No activo el dictado automáticamente"));
        assertTrue(voice.contains("handler.removeCallbacks(routeWatchdog)"));
        assertTrue(voice.contains("old.close()"));
        assertTrue(ear.contains("start(listener,false,Source.COMMUNICATION"));
        assertTrue(ear.contains("captureVisual.ready()"));
        assertTrue(ear.contains("borrowedCommunicationCapture(borrowed"));
    }
    @Test public void diagnosticDefaultRequiresPositiveClickAndRetainsOtherRoutes()throws Exception{
        String diagnostic=source("salve/presentation/ui/DirectAudioProbeDialog.java");
        assertTrue(diagnostic.contains(".setPositiveButton(\"Modo llamada\", null)"));
        assertTrue(diagnostic.contains("setOnClickListener(v -> { if (capture == null) start(EarCapture.Source.COMMUNICATION,true)"));
        assertTrue(diagnostic.contains(".setPositiveButton(\"Conservar ruta\",(d,w)->start(EarCapture.Source.COMMUNICATION,false))"));
        assertTrue(diagnostic.contains(".setNeutralButton(\"Reconocimiento\",(d,w)->start(EarCapture.Source.RECOGNITION,false))"));
        assertTrue(diagnostic.contains("if (!result.isSuccess())"));
        assertTrue(diagnostic.contains("No se activo el microfono"));
    }
    @Test public void actualVoiceEntryUsesRetryingDeadlineAndHonestCaptureStatus()throws Exception{
        String voice=source("salve/presentation/ui/LiveVoiceSession.java");
        assertTrue(voice.contains("new VoiceDeadlineWatchdog(loop,"));
        assertTrue(voice.contains("LiveVoiceSession::now, this::apply"));
        assertTrue(voice.contains("watchdog.arm()"));
        assertTrue(voice.contains("watchdog.cancel()"));
        assertTrue(voice.contains("VoiceDiagnosticLog.Event.TTS_REARM_PENDING"));
        assertTrue(voice.contains("VoiceDiagnosticLog.Event.WATCHDOG_EARLY_REARM"));
        assertTrue(voice.contains("VoiceDiagnosticLog.Event.CAPTURE_READY"));
        assertTrue(voice.contains("Preparando el siguiente turno; espera a Habla ahora."));
        assertTrue(voice.contains("case COOLDOWN:"));
        assertFalse(voice.contains("private final Runnable watchdog = () -> apply(loop.tick(now()))"));
    }
    @Test public void actualCallUsesPublicExternalRouteAndTicketScopedTtsAttributes()throws Exception{
        String voice=source("salve/presentation/ui/LiveVoiceSession.java");
        String port=source("salve/devices/AndroidCommunicationAudio.java");
        String motor=source("salve/core/MotorConversacional.java");
        assertTrue(port.contains("audio.getAvailableCommunicationDevices()"));
        assertTrue(port.contains("audio.setCommunicationDevice(d)"));
        assertTrue(port.contains("audio.addOnCommunicationDeviceChangedListener"));
        assertTrue(port.contains("audio.removeOnCommunicationDeviceChangedListener"));
        assertTrue(voice.contains("session.observeRoutes("));
        assertTrue(voice.contains("SpeechAudioPolicy.setHandsFree(communication.callAudioRequested())"));
        assertTrue(voice.contains("SpeechAudioPolicy.focusUsage(driving,explicitCall)"));
        assertTrue(motor.contains("boolean routed=routeSpeech(owner)"));
        assertTrue(motor.contains("owner != null && liveVoiceChannel.owns(owner)"));
        assertTrue(motor.contains("private void routeSpeech() { routeSpeech(null); }"));
        assertTrue(motor.contains(".setUsage(usage).build())==TextToSpeech.SUCCESS"));
        assertTrue(motor.contains("TTS_AUDIO_USAGE_REJECTED"));
        assertTrue(motor.contains("speechRouteUsage = null;"));
        assertTrue(motor.indexOf("speechRouteUsage = null;") < motor.indexOf("this.tts = created[0];"));
    }
    @Test public void actualEarTurnIsIsolatedAndRejectsUncertaintyBeforeAnyChatSubmission()throws Exception{
        String voice=source("salve/presentation/ui/LiveVoiceSession.java");
        String llm=source("salve/core/SalveLLM.java");
        String motor=source("salve/core/MotorConversacional.java");
        assertTrue(voice.contains("if(presence==null || !heard.dispatchable())"));
        assertTrue(voice.contains(":loop.perceptionRejected(token,timestamp)"));
        assertTrue(voice.indexOf("if(presence==null || !heard.dispatchable())")<voice.indexOf("apply(loop.recognized(token, heard.text, timestamp))"));
        assertTrue(motor.contains("pendingTone=heard==null || !heard.dispatchable()"));
        assertTrue(voice.contains("motor.acceptEarTone(presence==null?null:heard)"));
        assertTrue(voice.contains("Arrays.fill(wav,(byte)0)"));
        assertTrue(llm.contains("generatePreparedAudioResult(salve.core.voice.EarMode.PROMPT,wav,request,cancelled,salve.core.voice.EarMode.SYSTEM)"));
        assertTrue(llm.contains("generatePreparedAudioResult(salve.core.voice.EarMode.ORIGINAL_PROMPT,wav,request,cancelled)"));
        assertTrue(llm.contains("return generateAudioResult(prompt,wav,cancelled,null)")); // other audio questions retain their route
    }
    @Test public void threeWayGroundingDiagnosticIsSelectedExplicitlyAndNeverUsesMicrophone()throws Exception{
        String dialog=source("salve/presentation/ui/DirectAudioProbeDialog.java");
        assertTrue(dialog.contains("startSynthetic(expected,SyntheticMode.GROUNDING_SPEECH)"));
        assertTrue(dialog.contains("startSynthetic(\"\",SyntheticMode.GROUNDING_NOISE)"));
        assertTrue(dialog.contains("startSynthetic(\"\",SyntheticMode.GROUNDING_SILENCE)"));
        String synthetic=dialog.substring(dialog.indexOf("private void startSynthetic("),dialog.indexOf("private static String syntheticTrial"));
        assertFalse(synthetic.contains("new EarCapture"));
        assertFalse(synthetic.contains("requestPermissions"));
        assertTrue(synthetic.contains("probeLegacyConversationAudio(original,request,stopped)"));
        assertTrue(synthetic.contains("probeIsolatedConversationAudio(original,request,stopped)"));
        assertTrue(synthetic.contains("probeDirectAudio(original,request,stopped)"));
        assertTrue(synthetic.contains("sameConversationRoutes(a,aStats,b,bStats)"));
        assertTrue(synthetic.contains("matched(b,bStats,c,cStats)"));
        assertTrue(synthetic.contains("Arrays.fill(original,(byte)0)"));
        assertTrue(synthetic.contains("trimCache()"));
    }
    @Test public void actualVoiceRunsSpeechGateBeforeGemmaButSyntheticComparisonRemainsDiagnostic()throws Exception{
        String llm=source("salve/core/SalveLLM.java"),voice=source("salve/presentation/ui/LiveVoiceSession.java");
        String dialog=source("salve/presentation/ui/DirectAudioProbeDialog.java");
        String prepared=llm.substring(llm.indexOf("EarMode.Heard hearPrepared"),llm.indexOf("public synchronized ModelResult probeLegacyConversationAudio"));
        assertTrue(prepared.contains("SileroSpeechPresence.assess(appContext,wav"));
        assertTrue(prepared.indexOf("if(!presence.allowsSpeech())return")<prepared.indexOf("generatePreparedAudioResult(salve.core.voice.EarMode.PROMPT"));
        assertTrue(voice.contains("SPEECH_PRESENCE_RESULT"));
        assertTrue(voice.contains("presence==null || !heard.dispatchable()"));
        assertTrue(dialog.contains("startSynthetic(\"\",SyntheticMode.PRESENCE_SUITE)"));
        assertTrue(dialog.contains("runPresenceSuite(record,stopped,report)"));
        assertTrue(dialog.contains("A/B/C se ejecuta solo por diagnóstico, sin despacho"));
        assertTrue(dialog.contains("localDetectorOnly(mode)?null:SalveLLM.getInstance"));
    }
    @Test public void tonePilotOnlyUsesKnownSyntheticComparisonsAndNoConversationDispatch()throws Exception{
        String dialog=source("salve/presentation/ui/DirectAudioProbeDialog.java");
        assertTrue(dialog.contains("else if(which==8) startSynthetic(\"\",SyntheticMode.TONE_PILOT)"));
        assertTrue(dialog.contains("mode==SyntheticMode.PRESENCE_SUITE || mode==SyntheticMode.TONE_PILOT"));
        assertTrue(dialog.contains("localDetectorOnly(mode)?null:SalveLLM.getInstance"));
        assertTrue(dialog.contains("success=runTonePilot(record,stopped,report)"));
        String pilot=dialog.substring(dialog.indexOf("private boolean runTonePilot"),dialog.indexOf("private static String syntheticTrial"));
        assertTrue(pilot.contains("StationaryToneFixtures.buzzControl"));
        assertTrue(pilot.contains("NeuralVoice.diagnosticWav"));
        assertTrue(pilot.contains("StationaryTonePilot.compareSynthetic"));
        assertTrue(pilot.contains("Arrays.fill(voice,(byte)0)"));
        assertTrue(pilot.contains("Arrays.fill(sample,(byte)0)"));
        assertFalse(pilot.contains("EarCapture"));assertFalse(pilot.contains("generateAudio"));
        assertFalse(pilot.contains("MotorConversacional"));assertFalse(pilot.contains("enqueueOptional"));
        assertFalse(pilot.contains("AudioRecord"));assertFalse(pilot.contains("AudioTrack"));
        assertFalse(source("salve/core/SalveLLM.java").contains("StationaryTonePilot"));
        assertFalse(source("salve/presentation/ui/LiveVoiceSession.java").contains("StationaryTonePilot"));
    }
}