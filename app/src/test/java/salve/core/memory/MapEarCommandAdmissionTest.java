package salve.core.memory;
import org.junit.Test;
import java.time.LocalDate;
import java.util.Arrays;
import salve.core.voice.AudioProjectorPolicy;
import salve.core.voice.EarMode;
import salve.core.voice.SpeechPresenceGate;
import salve.devices.AudioClipRecorder;
import static org.junit.Assert.*;

public class MapEarCommandAdmissionTest {
    private static final LocalDate TODAY = LocalDate.of(2026,12,28);
    private static final String RECEIPT = "NPU Hexagon; "+AudioProjectorPolicy.BF16_RECEIPT+"; proyector ";
    private static SpeechPresenceGate.Result presence(float score) {
        short[] pcm = new short[2048]; Arrays.fill(pcm,(short)500);
        return SpeechPresenceGate.evaluate(AudioClipRecorder.wav(pcm,pcm.length,16000),
                ()->new SpeechPresenceGate.Scorer(){
                    public float score(float[] f){return score;}
                    public void close(){}
                },()->false);
    }
    private static EarMode.Heard heard(String words,String receipt,float score) {
        return EarMode.parseHeard("TEXTO: "+words+"\nTONO: natural").withReceipt(receipt).withSpeechPresence(presence(score));
    }
    @Test public void validNativeReceiptAndSpeechOfferProposalWithoutDispatching() {
        MapEarCommandAdmission.Proposal p=MapEarCommandAdmission.propose(heard("siguiente",RECEIPT+"OpenCL Adreno",.8f),TODAY);
        assertNotNull(p); assertEquals(MemoryExplorerQuery.Action.NEXT,p.command.action);
        assertEquals("siguiente",p.heard);
        assertEquals("NPU Hexagon (texto) · BF16 Adreno (audio)",p.backend);
        p=MapEarCommandAdmission.propose(heard("recuerdos de hoy sobre Nouclau",RECEIPT+"CPU",.8f),TODAY);
        assertNotNull(p); assertEquals(MemoryExplorerQuery.Action.DAY_AND_TEXT,p.command.action);
        assertEquals("NPU Hexagon (texto) · BF16 CPU (audio)",p.backend);
    }
    @Test public void noSpeechAndMissingEvidenceAreRejected() {
        assertNull(MapEarCommandAdmission.propose(heard("siguiente",RECEIPT+"CPU",.01f),TODAY));
        assertNull(MapEarCommandAdmission.propose(EarMode.parseHeard("TEXTO: siguiente").withReceipt(RECEIPT+"CPU"),TODAY));
        assertNull(MapEarCommandAdmission.propose(heard("[inaudible]",RECEIPT+"CPU",.8f),TODAY));
    }
    @Test public void missingOrUnconfirmedBackendCannotClaimHexagon() {
        assertNull(MapEarCommandAdmission.propose(heard("siguiente","NPU Hexagon",.8f),TODAY));
        assertNull(MapEarCommandAdmission.propose(heard("siguiente","CPU; "+AudioProjectorPolicy.BF16_RECEIPT+"; proyector CPU",.8f),TODAY));
        assertNull(MapEarCommandAdmission.propose(heard("siguiente",RECEIPT+"GPU desconocida",.8f),TODAY));
    }
    @Test public void incidentalWordsAndMutatingRequestsNeverBecomeMapCommands() {
        assertNull(MapEarCommandAdmission.propose(heard("la siguiente canción",RECEIPT+"CPU",.8f),TODAY));
        assertNull(MapEarCommandAdmission.propose(heard("borra los recuerdos",RECEIPT+"CPU",.8f),TODAY));
        assertNull(MapEarCommandAdmission.propose(heard("guarda mi voz",RECEIPT+"CPU",.8f),TODAY));
    }
}
