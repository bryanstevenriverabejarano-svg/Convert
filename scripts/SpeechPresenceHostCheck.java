import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import salve.core.voice.SileroOnnxVad;
import salve.core.voice.SpeechPresenceGate;
import salve.core.voice.SpeechPresenceFixtures;

/** Host-only streaming harness for the exact APK Java gate and ONNX wrapper. No PCM files. */
public final class SpeechPresenceHostCheck {
    public static void main(String[] args)throws Exception {
        if(args.length==2 && "--smoke".equals(args[0])){smoke(Files.readAllBytes(Path.of(args[1])));return;}
        if(args.length!=1)throw new IllegalArgumentException("Expected path to pinned ONNX");
        byte[] model=Files.readAllBytes(Path.of(args[0]));
        try(DataInputStream audio=new DataInputStream(System.in)){
            for(;;){
                int size=audio.readInt();if(size==0)break;
                if(size<44 || size>44+2*16000*17)throw new IllegalArgumentException("PCM length");
                byte[] wav=new byte[size];audio.readFully(wav);
                try{
                    SpeechPresenceGate.Result result=SpeechPresenceGate.evaluate(wav,()->SileroOnnxVad.open(model),()->false);
                    System.out.printf(Locale.ROOT,"%s\t%.6f\t%d\t%.4f\t%d\t%d%n",result.verdict,result.peakProbability,result.longestRunMs,result.gain,result.frames,result.latencyMs);
                    System.out.flush();
                }finally{Arrays.fill(wav,(byte)0);}
            }
        }finally{Arrays.fill(model,(byte)0);}
    }
    /** Real desktop ONNX JNI on CI: exact S263, silence, click/hum/tonal and other controls. */
    private static void smoke(byte[] model)throws Exception{
        String[] cases=SpeechPresenceFixtures.nonSpeechCases();
        for(int i=0;i<cases.length;i++){
            byte[] wav=SpeechPresenceFixtures.nonSpeech(i),copy=wav.clone();
            SpeechPresenceGate.Result result=SpeechPresenceGate.evaluate(wav,()->SileroOnnxVad.open(model),()->false);
            System.out.println(cases[i]+": "+result.summary());
            if(result.verdict!=SpeechPresenceGate.Verdict.NO_SPEECH && result.verdict!=SpeechPresenceGate.Verdict.UNCERTAIN)
                throw new IllegalStateException("non-speech admitted or detector unavailable: "+cases[i]);
            if((i==0 && result.frames!=0) || (i!=0 && result.frames<=0) || !Arrays.equals(copy,wav))
                throw new IllegalStateException("real JNI/PCM contract failed: "+cases[i]);
            Arrays.fill(wav,(byte)0);Arrays.fill(copy,(byte)0);
        }
        // Force one direct native call and verify finite recurrent output; no assertion that a tone is speech.
        try(SileroOnnxVad ved=SileroOnnxVad.open(model)){
            float p=ved.score(new float[512]);if(!Float.isFinite(p)||p<0||p>1)throw new IllegalStateException("VAD native probability");
        }
        Arrays.fill(model,(byte)0);System.out.println("PASS: "+cases.length+" non-speech controls, actual CPU JNI, unchanged PCM");
    }
}