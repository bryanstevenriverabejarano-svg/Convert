package salve.core.voice;
import org.junit.Test;
import java.util.Arrays;
import salve.devices.AudioClipRecorder;
import static org.junit.Assert.*;
public class StationaryToneFixturesTest{
    @Test public void exactFortyFiveCasesOnlyKnownPhrasesAndBoundedVariants(){
        assertEquals(45,StationaryToneFixtures.cases());assertEquals(6,StationaryToneFixtures.variants().length);
        String[] known=SyntheticAudioFixture.phrases();for(String p:StationaryToneFixtures.phrases())assertTrue(Arrays.asList(known).contains(p));
        for(int i=0;i<StationaryToneFixtures.BUZZ_CONTROLS;i++){byte[] a=StationaryToneFixtures.buzzControl(i);assertArrayEquals(a,StationaryToneFixtures.buzzControl(i));assertEquals(3000,DirectAudioProbe.inspect(a).durationMs);}
    }
    @Test public void mixturesAreDeterministicPreserveOriginalAndAreInBound(){
        short[] pcm=new short[4000];Arrays.fill(pcm,(short)1200);byte[] raw=AudioClipRecorder.wav(pcm,pcm.length,16000),copy=raw.clone();
        for(int i=0;i<4;i++)for(int j=0;j<6;j++){byte[] a=StationaryToneFixtures.speechVariant(raw,i,j);assertArrayEquals(a,StationaryToneFixtures.speechVariant(raw,i,j));assertTrue(DirectAudioProbe.inspect(a).durationMs<=17000);}
        assertArrayEquals(copy,raw);
    }
    @Test public void metricsOnlyCountEvaluatedPairsAndConjunctionCannotPromote(){
        byte[] raw=StationaryTonePilotTest.buzz(48000);
        StationaryToneFixtures.Counts c=new StationaryToneFixtures.Counts();
        c.add(false,StationaryTonePilot.compareSynthetic(raw,StationaryTonePilotTest.scores(.8f,.05f),()->false));
        c.add(false,StationaryTonePilot.compareSynthetic(raw,StationaryTonePilotTest.scores(.05f,.8f),()->false));
        c.add(true,StationaryTonePilot.compareSynthetic(raw,StationaryTonePilotTest.scores(.8f,.8f),()->false));
        assertEquals(1,c.baselineFp);assertEquals(0,c.candidateFp);assertEquals(2,c.candidateTn);assertEquals(1,c.vetoed);assertEquals(1,c.candidateTp);
        c.add(true,StationaryTonePilot.compareSynthetic(raw,StationaryTonePilotTest.scores(.8f),()->true));
        assertEquals(1,c.unevaluated);assertEquals(1,c.candidateTp);
    }
}