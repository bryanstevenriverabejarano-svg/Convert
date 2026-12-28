package salve.core.voice;

import java.util.Arrays;
import java.util.function.BooleanSupplier;
import salve.devices.AudioClipRecorder;

/** Host/synthetic diagnostics only. Not connected to the voice dispatch gate.
 * Retains raw PCM; a filtered copy is used solely for an optional VAD comparison. */
public final class StationaryTonePilot {
    private StationaryTonePilot(){}
    static final int N=1024, HOP=256, PAD=512, BINS=513, RATE=16000;
    static final long LIMIT_MS=4000;
    public enum State { NOT_APPLICABLE, FILTERED, CANCELLED, UNAVAILABLE }
    public static final class Filter implements AutoCloseable {
        public final State state; public final int tones; public final long ms;
        private byte[] wav;
        private Filter(State state,int tones,long ms,byte[] wav){this.state=state;this.tones=tones;this.ms=ms;this.wav=wav;}
        public byte[] diagnosticWav(){if(state!=State.FILTERED||wav==null)throw new IllegalStateException("no filtered copy");return wav;}
        public void close(){if(wav!=null){Arrays.fill(wav,(byte)0);wav=null;}}
    }
    public static final class Comparison {
        public final SpeechPresenceGate.Result baseline,filtered;public final State filterState;public final int tones;
        public final long filterMs,totalMs; public final boolean evaluated,candidate;
        private Comparison(SpeechPresenceGate.Result baseline,SpeechPresenceGate.Result filtered,State s,int tones,long filterMs,long totalMs){
            this.baseline=baseline;this.filtered=filtered;this.filterState=s;this.tones=tones;this.filterMs=filterMs;this.totalMs=totalMs;
            evaluated=valid(baseline) && (s==State.NOT_APPLICABLE || (s==State.FILTERED && valid(filtered)));
            candidate=evaluated && baseline.allowsSpeech() && (s==State.NOT_APPLICABLE || filtered.allowsSpeech());
        }
        private static boolean valid(SpeechPresenceGate.Result r){return r!=null && r.verdict!=SpeechPresenceGate.Verdict.UNAVAILABLE && r.verdict!=SpeechPresenceGate.Verdict.CANCELLED;}
    }
    /** Explicitly invoked on test-generated WAV only. No path to conversation or microphone. */
    public static Comparison compareSynthetic(byte[] wav,SpeechPresenceGate.Factory factory,BooleanSupplier cancelled){
        return compareSynthetic(wav,(clip,stop)->SpeechPresenceGate.evaluate(clip,factory,stop),cancelled);
    }
    @FunctionalInterface public interface Detector { SpeechPresenceGate.Result assess(byte[] synthetic,BooleanSupplier stopped); }
    public static Comparison compareSynthetic(byte[] wav,Detector detector,BooleanSupplier cancelled){
        long start=System.nanoTime();
        SpeechPresenceGate.Result before=detector.assess(wav,cancelled);
        // Keep failures distinct; this is not a production admission decision.
        if(!Comparison.valid(before))return new Comparison(before,null,State.UNAVAILABLE,0,0,elapsed(start));
        try(Filter f=suppress(wav,cancelled)){
            SpeechPresenceGate.Result after=f.state==State.FILTERED?detector.assess(f.diagnosticWav(),cancelled):null;
            return new Comparison(before,after,f.state,f.tones,f.ms,elapsed(start));
        }
    }
    static Filter suppress(byte[] wav,BooleanSupplier cancelled){
        long start=System.nanoTime();
        try{DirectAudioProbe.inspect(wav);}catch(IllegalArgumentException ex){return status(State.UNAVAILABLE,0,start,null);}
        int samples=(wav.length-44)/2;
        if(stopped(cancelled,start))return status(State.CANCELLED,0,start,null);
        if(samples<RATE)return status(State.NOT_APPLICABLE,0,start,null);
        int length=samples+2*PAD+N, frames=(length-N)/HOP+1;
        double[] x=new double[length],window=new double[N],re=new double[N],im=new double[N],energy=new double[frames];
        double[][] mag=null; double[] reconstruction=null,weight=null;short[] pcm=null;
        try{
            for(int i=0;i<samples;i++){int p=44+2*i;x[PAD+i]=((short)((wav[p]&255)|((wav[p+1]&255)<<8)))/32768.0;}
            for(int j=0;j<N;j++)window[j]=.5-.5*Math.cos(2*Math.PI*j/(N-1));
            mag=new double[frames][BINS];double maximum=0;
            for(int k=0;k<frames;k++){
                if(stopped(cancelled,start))return status(State.CANCELLED,0,start,null);
                spectrum(x,k*HOP,window,re,im);double e=0;
                for(int b=0;b<BINS;b++){double a=Math.hypot(re[b],im[b]);mag[k][b]=a;e+=a*a;}
                energy[k]=e;maximum=Math.max(maximum,e);
            }
            int[] active=new int[frames];double[] frameMax=new double[frames];int count=0;
            for(int k=0;k<frames;k++)if(energy[k]>maximum*.025){active[count++]=k;for(double a:mag[k])frameMax[k]=Math.max(frameMax[k],a);}
            if(count<30)return status(State.NOT_APPLICABLE,0,start,null);
            double[] values=new double[count],flank=new double[6],median=new double[BINS],persistent=new double[BINS];
            final int[] side={-6,-5,-4,4,5,6};
            for(int b=0;b<BINS;b++){
                if(stopped(cancelled,start))return status(State.CANCELLED,0,start,null);
                int hits=0;
                for(int k=0;k<count;k++){
                    int j=active[k];double a=mag[j][b];values[k]=a;
                    for(int f=0;f<6;f++)flank[f]=mag[j][(b+side[f]+BINS)%BINS];
                    Arrays.sort(flank);double ref=(flank[2]+flank[3])*.5+1e-10;
                    if(a>4*ref&&a>frameMax[j]*.08)hits++;
                }
                Arrays.sort(values);median[b]=(values[(count-1)/2]+values[count/2])*.5;
                persistent[b]=hits/(double)count;
            }
            boolean[] masked=new boolean[BINS];int tones=0;
            for(int b=6;b<BINS-6;b++)if(persistent[b]>=.72&&median[b]>=median[b-1]&&median[b]>=median[b+1]){
                tones++;for(int q=b-2;q<=b+2;q++)masked[q]=true;
            }
            if(tones<2||tones>14)return status(State.NOT_APPLICABLE,tones,start,null);
            double total=0,tonal=0;for(int b=0;b<BINS;b++){double e=median[b]*median[b];total+=e;if(masked[b])tonal+=e;}
            if(tonal/Math.max(1e-12,total)<.25)return status(State.NOT_APPLICABLE,tones,start,null);
            reconstruction=new double[length];weight=new double[length];
            for(int k=0;k<frames;k++){
                if(stopped(cancelled,start))return status(State.CANCELLED,tones,start,null);
                int offset=k*HOP;spectrum(x,offset,window,re,im);
                for(int j=0;j<N;j++)if(masked[Math.min(j,N-j)]){re[j]*=.08;im[j]*=.08;}
                fft(re,im,true);
                for(int j=0;j<N;j++){reconstruction[offset+j]+=re[j]*window[j];weight[offset+j]+=window[j]*window[j];}
            }
            pcm=new short[samples];
            for(int i=0;i<samples;i++){double a=reconstruction[PAD+i]/Math.max(1e-10,weight[PAD+i]);pcm[i]=(short)Math.round(Math.max(-1,Math.min(1,a))*32767);}
            if(stopped(cancelled,start))return status(State.CANCELLED,tones,start,null);
            return status(State.FILTERED,tones,start,AudioClipRecorder.wav(pcm,samples,RATE));
        }catch(RuntimeException|OutOfMemoryError ex){return status(State.UNAVAILABLE,0,start,null);}
        finally{
            Arrays.fill(x,0);Arrays.fill(re,0);Arrays.fill(im,0);Arrays.fill(energy,0);
            if(mag!=null)for(double[] row:mag)Arrays.fill(row,0);
            if(reconstruction!=null)Arrays.fill(reconstruction,0);if(weight!=null)Arrays.fill(weight,0);
            if(pcm!=null)Arrays.fill(pcm,(short)0);
        }
    }
    private static Filter status(State s,int count,long start,byte[] wav){return new Filter(s,count,elapsed(start),wav);}
    private static long elapsed(long start){return Math.max(0L,(System.nanoTime()-start)/1000000L);}
    private static boolean stopped(BooleanSupplier cancelled,long start){return cancelled.getAsBoolean()||Thread.currentThread().isInterrupted()||elapsed(start)>=LIMIT_MS;}
    private static void spectrum(double[] x,int offset,double[] win,double[] re,double[] im){
        for(int j=0;j<N;j++){re[j]=x[offset+j]*win[j];im[j]=0;}
        fft(re,im,false);
    }
    /** In-place radix-2 FFT, deterministic bounded length. */
    static void fft(double[] re,double[] im,boolean inverse){
        int n=re.length;for(int i=1,j=0;i<n;i++){int bit=n>>>1;for(;(j&bit)!=0;bit>>>=1)j^=bit;j^=bit;if(i<j){double t=re[i];re[i]=re[j];re[j]=t;t=im[i];im[i]=im[j];im[j]=t;}}
        for(int len=2;len<=n;len<<=1){double angle=(inverse?2:-2)*Math.PI/len, wrStep=Math.cos(angle), wiStep=Math.sin(angle);
            for(int i=0;i<n;i+=len){double wr=1,wi=0;for(int j=0;j<len/2;j++){
                int a=i+j,b=a+len/2;double br=re[b]*wr-im[b]*wi,bi=re[b]*wi+im[b]*wr;
                re[b]=re[a]-br;im[b]=im[a]-bi;re[a]+=br;im[a]+=bi;
                double next=wr*wrStep-wi*wiStep;wi=wr*wiStep+wi*wrStep;wr=next;
            }}
        }
        if(inverse)for(int i=0;i<n;i++){re[i]/=n;im[i]/=n;}
    }
}