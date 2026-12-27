package salve.core.voice;

/** Bounded local diagnostic: audio goes to the model, not to an intermediate transcript or tool router. */
public final class DirectAudioProbe {
    private DirectAudioProbe() { }
    public static final String SYSTEM = "Eres Salve. Esta es una prueba local de comprension auditiva. "
            + "No supongas la identidad de quien habla ni uses conversaciones anteriores.";
    public static final String PROMPT = "Escucha el audio adjunto y contesta directamente a lo que pide o dice. "
            + "No generes una transcripcion intermedia. Si no comprendes el sonido, pide que repita. "
            + "No inventes palabras, no hagas afirmaciones de haber ejecutado acciones ni uses herramientas.";
    public static final class Signal {
        public final int durationMs, peak;
        public final double rms;
        private Signal(int durationMs, int peak, double rms) { this.durationMs = durationMs; this.peak = peak; this.rms = rms; }
    }
    /** Accept only AudioClipRecorder's canonical 16 kHz, mono, signed PCM WAV, never more than 17 s. */
    public static Signal inspect(byte[] wav) {
        if (wav == null || wav.length < 44 + 2 * 1600 || wav.length > 44 + 2 * 16000 * 17
                || !is(wav,0,"RIFF") || !is(wav,8,"WAVE") || !is(wav,12,"fmt ") || !is(wav,36,"data")
                || le(wav,4,4) != wav.length-8 || le(wav,16,4) != 16 || le(wav,20,2) != 1
                || le(wav,22,2) != 1 || le(wav,24,4) != 16000 || le(wav,28,4) != 32000
                || le(wav,32,2) != 2 || le(wav,34,2) != 16 || le(wav,40,4) != wav.length-44
                || ((wav.length-44)&1) != 0) throw new IllegalArgumentException("Audio PCM no valido");
        int samples = (wav.length-44)/2, peak=0;
        double energy=0;
        for (int i=44; i<wav.length; i+=2) {
            int v=(short)le(wav,i,2); peak=Math.max(peak,Math.abs(v)); energy += (double)v*v;
        }
        return new Signal(samples*1000/16000,peak,Math.sqrt(energy/samples));
    }
    private static boolean is(byte[] a,int i,String s) {
        for(int j=0;j<s.length();j++) if(a[i+j]!=(byte)s.charAt(j)) return false;
        return true;
    }
    private static int le(byte[] a,int i,int count) {
        int v=0; for(int j=0;j<count;j++) v |= (a[i+j]&255)<<(8*j); return v;
    }
}
