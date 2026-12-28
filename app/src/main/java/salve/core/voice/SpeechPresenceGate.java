package salve.core.voice;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Acoustic speech-presence admission, not transcription or speaker identification.
 * Evaluate the full canonical PCM without modifying it. A model score is only evidence. */
public final class SpeechPresenceGate {
    private SpeechPresenceGate(){}
    static final int FRAME_SAMPLES=512, SAMPLE_RATE=16000;
    static final int MIN_RUN_SAMPLES=1536; // 96 ms, retain brief legitimate replies
    static final float RUN_THRESHOLD=0.30f, PEAK_THRESHOLD=0.50f, NO_SPEECH_PEAK=0.25f;
    static final double MAX_GAIN=16.0, TARGET_RMS=0.075, MAX_PEAK=0.85;
    static final long MAX_CHECK_MS=8000;
    public enum Verdict { SPEECH, NO_SPEECH, UNCERTAIN, UNAVAILABLE, CANCELLED }
    public interface Scorer extends AutoCloseable {
        float score(float[] frame)throws Exception;
        @Override void close()throws Exception;
    }
    @FunctionalInterface public interface Factory { Scorer open()throws Exception; }
    public static final class Result {
        public final Verdict verdict;
        public final int durationMs,frames,longestRunMs;
        public final float peakProbability;
        public final double gain;
        public final long latencyMs;
        private Result(Verdict verdict,int durationMs,int frames,int longestRunSamples,float peak,double gain,long latency){
            this.verdict=verdict;this.durationMs=durationMs;this.frames=frames;this.longestRunMs=longestRunSamples*1000/SAMPLE_RATE;
            this.peakProbability=peak;this.gain=gain;this.latencyMs=latency;
        }
        public boolean allowsSpeech(){return verdict==Verdict.SPEECH;}
        public String summary(){return String.format(Locale.ROOT,"VAD Silero %s; %d ms; %d ventanas; pico %.3f; tramo %d ms; ganancia solo VAD %.2fx; %d ms de control",
                verdict,durationMs,frames,peakProbability,longestRunMs,gain,latencyMs);}
    }
    private static long elapsed(long start){return Math.max(0L,(System.nanoTime()-start)/1_000_000L);}
    private static boolean stopped(BooleanSupplier cancelled,long start){return cancelled.getAsBoolean() || Thread.currentThread().isInterrupted() || elapsed(start)>=MAX_CHECK_MS;}
    private static int sample(byte[] wav,int index){int off=44+index*2;return (short)((wav[off]&255)|((wav[off+1]&255)<<8));}
    public static Result evaluate(byte[] wav,Factory factory,BooleanSupplier cancelled){
        long start=System.nanoTime();
        DirectAudioProbe.Signal signal;
        try{signal=DirectAudioProbe.inspect(wav);}catch(IllegalArgumentException invalid){return new Result(Verdict.UNAVAILABLE,0,0,0,0,1,elapsed(start));}
        if(stopped(cancelled,start))return new Result(Verdict.CANCELLED,signal.durationMs,0,0,0,1,elapsed(start));
        if(signal.peak==0)return new Result(Verdict.NO_SPEECH,signal.durationMs,0,0,0,1,elapsed(start));
        // Bounded gain is applied only to temporary model input, never to the WAV sent to Gemma.
        double gain=Math.max(1.0,Math.min(MAX_GAIN,Math.min(TARGET_RMS*32768/Math.max(1.0,signal.rms),MAX_PEAK*32768/signal.peak)));
        int totalSamples=(wav.length-44)/2,frames=0,run=0,longest=0;
        float peak=0,runPeak=0;boolean sustained=false;
        float[] frame=new float[FRAME_SAMPLES];
        try(Scorer scorer=factory.open()) {
            for(int offset=0;offset<totalSamples;offset+=FRAME_SAMPLES) {
                if(stopped(cancelled,start))return new Result(Verdict.CANCELLED,signal.durationMs,frames,longest,peak,gain,elapsed(start));
                int count=Math.min(FRAME_SAMPLES,totalSamples-offset);
                Arrays.fill(frame,0f);
                for(int i=0;i<count;i++)frame[i]=(float)(sample(wav,offset+i)*gain/32768.0);
                float p=scorer.score(frame);
                if(!Float.isFinite(p) || p<0 || p>1)throw new IllegalStateException("Invalid VAD probability");
                frames++;peak=Math.max(peak,p);
                if(p>=RUN_THRESHOLD){run+=count;runPeak=Math.max(runPeak,p);longest=Math.max(longest,run);
                    if(run>=MIN_RUN_SAMPLES && runPeak>=PEAK_THRESHOLD)sustained=true;
                }else{run=0;runPeak=0;}
            }
        }catch(Exception|LinkageError|OutOfMemoryError unavailable){
            return new Result(stopped(cancelled,start)?Verdict.CANCELLED:Verdict.UNAVAILABLE,signal.durationMs,frames,longest,peak,gain,elapsed(start));
        }finally{Arrays.fill(frame,0f);}
        Verdict verdict=stopped(cancelled,start)?Verdict.CANCELLED:sustained?Verdict.SPEECH:peak<NO_SPEECH_PEAK?Verdict.NO_SPEECH:Verdict.UNCERTAIN;
        return new Result(verdict,signal.durationMs,frames,longest,peak,gain,elapsed(start));
    }
}