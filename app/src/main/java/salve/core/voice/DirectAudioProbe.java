package salve.core.voice;

/** Bounded local diagnostic: audio goes to the model, not to an intermediate transcript or tool router. */
public final class DirectAudioProbe {
    private DirectAudioProbe() { }
    public static final String SYSTEM = "Eres Salve. Esta es una prueba local de comprension auditiva. "
            + "No supongas la identidad de quien habla ni uses conversaciones anteriores.";
    public static final String PROMPT = "Escucha el audio adjunto y contesta directamente a lo que pide o dice. "
            + "Si el audio menciona datos como nombres, cantidades o codigos, confirma solo los datos que hayas oido, en el mismo orden. No generes una transcripcion intermedia. Si no comprendes el sonido, pide que repita. "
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
    public static final class Prepared {
        public final byte[] wav;
        public final Signal raw, processed;
        public final double gain;
        private Prepared(byte[] wav, Signal raw, Signal processed, double gain) {
            this.wav = wav; this.raw = raw; this.processed = processed; this.gain = gain;
        }
    }

    /**
     * Conservative local preparation for the diagnostic, not speech recognition.
     * Remove only quiet edges with 500 ms padding, never internal pauses, and boost weak
     * PCM by up to 4x without clipping. Original bytes are untouched and never stored.
     */
    public static Prepared prepare(byte[] input) {
        Signal raw = inspect(input);
        if (raw.peak == 0) return new Prepared(input.clone(), raw, raw, 1.0);
        final int samples = (input.length - 44) / 2, frame = 320, padding = 8000;
        int frames = (samples + frame - 1) / frame;
        double[] rms = new double[frames];
        for (int i = 0; i < frames; i++) {
            int from = i * frame, to = Math.min(samples, from + frame);
            double energy = 0;
            for (int j = from; j < to; j++) {
                int value = (short)le(input, 44 + 2*j, 2);
                energy += (double)value * value;
            }
            rms[i] = Math.sqrt(energy / (to - from));
        }
        double[] sorted = rms.clone(); java.util.Arrays.sort(sorted);
        double threshold = Math.min(140.0, Math.max(30.0, sorted[frames / 5] * 1.5 + 15.0));
        int first = -1, last = -1, consecutive = 0;
        for (int i = 0; i < frames; i++) {
            consecutive = rms[i] > threshold ? consecutive + 1 : 0;
            if (consecutive >= 3) {
                if (first < 0) first = i - 2;
                last = i;
            }
        }
        int start = 0, end = samples;
        if (first >= 0) {
            // Keep at least a half second around the candidate voice; never delete internal silence.
            start = Math.max(0, first * frame - padding);
            end = Math.min(samples, (last + 1) * frame + padding);
            if (end - start < 8000) { start = 0; end = samples; }
        }
        int count = end - start, peak = 0;
        double energy = 0;
        for (int i = start; i < end; i++) {
            int value = (short)le(input, 44 + 2*i, 2);
            peak = Math.max(peak, Math.abs(value)); energy += (double)value * value;
        }
        double level = Math.sqrt(energy / count);
        double gain = peak == 0 ? 1.0 : Math.max(1.0, Math.min(4.0,
                Math.min(24000.0 / peak, 2000.0 / Math.max(1.0, level))));
        byte[] output = new byte[44 + 2*count];
        System.arraycopy(input, 0, output, 0, 44);
        put(output, 4, output.length-8, 4);
        put(output, 40, output.length-44, 4);
        for (int i = 0; i < count; i++) {
            int value = (short)le(input, 44 + 2*(i+start), 2);
            int adjusted = (int)Math.round(value * gain);
            put(output, 44 + 2*i, Math.max(-32768, Math.min(32767, adjusted)), 2);
        }
        return new Prepared(output, raw, inspect(output), gain);
    }
    private static void put(byte[] a, int i, int value, int bytes) {
        for (int j = 0; j < bytes; j++) a[i+j] = (byte)(value >>> (8*j));
    }
    private static boolean is(byte[] a,int i,String s) {
        for(int j=0;j<s.length();j++) if(a[i+j]!=(byte)s.charAt(j)) return false;
        return true;
    }
    private static int le(byte[] a,int i,int count) {
        int v=0; for(int j=0;j<count;j++) v |= (a[i+j]&255)<<(8*j); return v;
    }
}
