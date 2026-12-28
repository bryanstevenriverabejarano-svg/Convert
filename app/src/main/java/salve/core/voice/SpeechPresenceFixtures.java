package salve.core.voice;

import java.util.Random;
import java.util.Locale;
import salve.devices.AudioClipRecorder;

/** Fixed in-memory QA-only stimuli. No recorded audio and no assumption these cover real noises. */
public final class SpeechPresenceFixtures {
    private SpeechPresenceFixtures(){}
    static final int RATE=16000;
    public static String[] nonSpeechCases(){return new String[]{"silencio exacto","ruido S263","ruido blanco","tono 440 Hz","zumbido 60+120 Hz","clics aislados","ráfagas tonales","ruido bajo","ruido filtrado"};}
    public static byte[] nonSpeech(int kind){
        if(kind==0 || kind==1)return SyntheticAudioFixture.noSpeechWav(kind==1);
        short[] pcm=new short[3*RATE];Random random=new Random(8731);double[] recent=new double[10];double sum=0;
        for(int i=0;i<pcm.length;i++){
            double t=i/(double)RATE,white=(random.nextDouble()*2-1)*0.12, x;
            switch(kind){
                case 2:x=white;break;
                case 3:x=0.12*Math.sin(2*Math.PI*440*t);break;
                case 4:x=0.20*Math.sin(2*Math.PI*60*t)+0.06*Math.sin(2*Math.PI*120*t);break;
                case 5:x=i>=1000 && (i-1000)%3200==0?0.6:0;break;
                case 6:x=((i/2500)%2==0?0.12:0.02)*(Math.sin(2*Math.PI*330*t)+Math.sin(2*Math.PI*660*t))*0.5;break;
                case 7:x=white*0.04;break;
                case 8:sum+=white-recent[i%recent.length];recent[i%recent.length]=white;x=sum*0.3;break;
                default:throw new IllegalArgumentException("non-speech fixture");
            }
            pcm[i]=quantize(x);
        }
        byte[] wav=AudioClipRecorder.wav(pcm,pcm.length,RATE);java.util.Arrays.fill(pcm,(short)0);return wav;
    }
    public static String[] variants(){return new String[]{"original","nivel 10%","nivel 3%","nivel 1%","ruido +10 dB SNR","ruido 0 dB SNR","ruido -5 dB SNR"};}
    private static double sample(byte[] wav,int i){int p=44+2*i;return (short)((wav[p]&255)|((wav[p+1]&255)<<8))/32768.0;}
    private static short quantize(double x){return (short)Math.round(Math.max(-1,Math.min(1,x))*32767);}
    /** Same length/time: alter only the explicit synthetic fixture, not a live input. */
    public static byte[] speechVariant(byte[] original,int phraseIndex,int variant){
        DirectAudioProbe.inspect(original);
        if(variant==0)return original.clone();
        int count=(original.length-44)/2;
        short[] pcm=new short[count];
        if(variant>=1 && variant<=3){double gain=variant==1?0.1:variant==2?0.03:0.01;
            for(int i=0;i<count;i++)pcm[i]=quantize(sample(original,i)*gain);
        }else if(variant>=4 && variant<=6){
            double signalEnergy=0,noiseEnergy=0;Random random=new Random(900L+phraseIndex);
            for(int i=0;i<count;i++){double x=sample(original,i),n=random.nextDouble()*2-1;signalEnergy+=x*x;noiseEnergy+=n*n;}
            double snr=variant==4?10:variant==5?0:-5;
            double gain=Math.sqrt(signalEnergy/Math.max(1e-12,noiseEnergy))*Math.pow(10,-snr/20);
            random=new Random(900L+phraseIndex);
            for(int i=0;i<count;i++)pcm[i]=quantize(sample(original,i)+(random.nextDouble()*2-1)*gain);
        }else throw new IllegalArgumentException("speech variant");
        byte[] wav=AudioClipRecorder.wav(pcm,count,RATE);java.util.Arrays.fill(pcm,(short)0);return wav;
    }
    public static final class Counts {
        public int baselineTp,baselineFp,baselineTn,baselineFn,candidateTp,candidateFp,candidateTn,candidateFn,unavailable;
        public void add(boolean expectedSpeech,boolean baseline,SpeechPresenceGate.Result result){
            if(result.verdict==SpeechPresenceGate.Verdict.UNAVAILABLE || result.verdict==SpeechPresenceGate.Verdict.CANCELLED){unavailable++;return;}
            if(expectedSpeech){if(baseline)baselineTp++;else baselineFn++;if(result.allowsSpeech())candidateTp++;else candidateFn++;}
            else {if(baseline)baselineFp++;else baselineTn++;if(result.allowsSpeech())candidateFp++;else candidateTn++;}
        }
        public String summary(){return String.format(Locale.ROOT,"Anterior (señal no cero): VP %d, FP %d, VN %d, FN %d. VAD: VP %d, FP %d, VN %d, FN %d. No evaluados %d.",
                baselineTp,baselineFp,baselineTn,baselineFn,candidateTp,candidateFp,candidateTn,candidateFn,unavailable);}
    }
}