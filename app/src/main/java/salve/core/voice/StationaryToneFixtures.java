package salve.core.voice;

import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import salve.devices.AudioClipRecorder;

/** Only known generated stimuli for the voluntary tone pilot, never mic/user audio. */
public final class StationaryToneFixtures {
    private StationaryToneFixtures(){}
    public static final int BUZZ_CONTROLS=12, VARIANTS=6, RATE=16000;
    private static final int[] PHRASE_INDICES={5,6,7,3}; // existing known fixture set only
    public static String[] phrases(){String[] source=SyntheticAudioFixture.phrases(),out=new String[PHRASE_INDICES.length];for(int i=0;i<out.length;i++)out[i]=source[PHRASE_INDICES[i]];return out;}
    public static String[] variants(){return new String[]{"original","nivel 1%","ruido blanco -5 dB SNR","zumbido +10 dB SNR","zumbido 0 dB SNR","zumbido -5 dB SNR"};}
    public static int cases(){return SpeechPresenceFixtures.nonSpeechCases().length+BUZZ_CONTROLS+phrases().length*VARIANTS;}
    public static byte[] buzzControl(int index){
        if(index<0||index>=BUZZ_CONTROLS)throw new IllegalArgumentException("fixture index");
        double[] buzz=buzz(16001L+index/2,3*RATE,index%2!=0);
        short[] pcm=new short[buzz.length];try{for(int i=0;i<pcm.length;i++)pcm[i]=quant(buzz[i]);return AudioClipRecorder.wav(pcm,pcm.length,RATE);}
        finally{Arrays.fill(pcm,(short)0);Arrays.fill(buzz,0);}
    }
    public static byte[] speechVariant(byte[] synthetic,int phrase,int variant){
        DirectAudioProbe.inspect(synthetic);
        if(phrase<0||phrase>=PHRASE_INDICES.length||variant<0||variant>=VARIANTS)throw new IllegalArgumentException("fixture index");
        if(variant<3)return SpeechPresenceFixtures.speechVariant(synthetic,PHRASE_INDICES[phrase],variant==0?0:variant==1?3:6);
        int n=(synthetic.length-44)/2;
        if(n>16*RATE)throw new IllegalArgumentException("fixture too long for padded confirmation");
        int samples=Math.max(3*RATE,n+RATE);
        double[] noise=buzz(17101L+phrase,samples,phrase%2!=0);
        short[] pcm=new short[samples];try{
            double e=0,ne=0;for(int i=0;i<n;i++){double x=sample(synthetic,i);e+=x*x;}for(double a:noise)ne+=a*a;
            double snr=variant==3?10:variant==4?0:-5,scale=Math.sqrt(e/Math.max(1e-12,ne))*Math.pow(10,-snr/20);
            for(int i=0;i<samples;i++){int j=i-RATE/2;double x=j>=0&&j<n?sample(synthetic,j):0;pcm[i]=quant(x+noise[i]*scale);}
            return AudioClipRecorder.wav(pcm,pcm.length,RATE);
        }finally{Arrays.fill(noise,0);Arrays.fill(pcm,(short)0);}
    }
    private static double[] buzz(long seed,int n,boolean drift){
        Random r=new Random(seed);int count=3+r.nextInt(5);double[] f=new double[count],phase=new double[count],amp=new double[count],d=new double[count];
        for(int k=0;k<count;k++){f[k]=130+1670*r.nextDouble();phase[k]=2*Math.PI*r.nextDouble();amp[k]=.6+.7*r.nextDouble();d[k]=drift?-3+6*r.nextDouble():0;}
        double rhythm=2+3*r.nextDouble(), rhythmPhase=2*Math.PI*r.nextDouble(),max=0;double[] out=new double[n];
        for(int i=0;i<n;i++){
            double t=i/(double)RATE,v=0;for(int k=0;k<count;k++)v+=amp[k]*Math.sin(2*Math.PI*(f[k]*t+d[k]*t*t)+phase[k]);
            v*=.12+Math.max(0,Math.sin(2*Math.PI*rhythm*t+rhythmPhase));out[i]=v;max=Math.max(max,Math.abs(v));
        }
        for(int i=0;i<n;i++)out[i]=.18*out[i]/Math.max(1e-9,max)+(drift?(r.nextDouble()*2-1)*.015:0);
        return out;
    }
    private static double sample(byte[] wav,int i){int p=44+2*i;return (short)((wav[p]&255)|((wav[p+1]&255)<<8))/32768.0;}
    private static short quant(double x){return (short)Math.round(Math.max(-1,Math.min(1,x))*32767);}
    /** Confusion matrix over exactly the same evaluated pairs. No false measurement when unavailable. */
    public static final class Counts {
        public int baselineTp,baselineFp,baselineTn,baselineFn,candidateTp,candidateFp,candidateTn,candidateFn,unevaluated,filtered,vetoed;
        public long baselineMs,confirmationMs,totalMs;
        public void add(boolean expected,StationaryTonePilot.Comparison result){
            if(!result.evaluated){unevaluated++;return;}
            boolean a=result.baseline.allowsSpeech(),b=result.candidate;
            if(expected){if(a)baselineTp++;else baselineFn++;if(b)candidateTp++;else candidateFn++;}
            else{if(a)baselineFp++;else baselineTn++;if(b)candidateFp++;else candidateTn++;}
            if(result.filterState==StationaryTonePilot.State.FILTERED)filtered++;
            if(a&&!b)vetoed++;
            baselineMs+=result.baseline.latencyMs;
            confirmationMs+=result.filterMs+(result.filtered==null?0:result.filtered.latencyMs);
            totalMs+=result.totalMs;
        }
        public String summary(){return String.format(Locale.ROOT,"VAD actual: VP %d, FP %d, VN %d, FN %d. Confirmación experimental (ambos): VP %d, FP %d, VN %d, FN %d. Filtro aplicado %d; vetos %d; no evaluados %d. Tiempo detector %d ms, confirmación adicional %d ms, total %d ms.",
            baselineTp,baselineFp,baselineTn,baselineFn,candidateTp,candidateFp,candidateTn,candidateFn,filtered,vetoed,unevaluated,baselineMs,confirmationMs,totalMs);}
    }
}