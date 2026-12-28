package salve.core.voice;

import java.text.Normalizer;
import java.util.Locale;
import salve.devices.AudioClipRecorder;

/** Public, fixed, short Spanish QA samples; expected text never enters the perception prompt. */
public final class SyntheticAudioFixture {
    private SyntheticAudioFixture() {}
    public static final String[] phrases() {
        return new String[] {
                "Hay cinco platos blancos sobre la mesa.",
                "Mañana recogeré tres libros y una bufanda roja.",
                "El tren sale a las siete y llevo una mochila verde.",
                "La carpeta naranja está debajo del vaso azul.",
                "Tengo siete naranjas y una taza blanca.",
                "Sí.", "No.", "Hola.", "¿Qué tal?"
        };
    }

    /** Resample float source to 16k PCM; finite samples only, preserve complete duration. */
    public static byte[] wav(float[] samples, int sourceRate) {
        if (samples == null || sourceRate < 8000 || sourceRate > 48000
                || samples.length > 17L * sourceRate || samples.length < sourceRate / 10)
            throw new IllegalArgumentException("Invalid fixture duration or sample rate");
        for (float sample : samples)
            if (!Float.isFinite(sample) || Math.abs(sample) > 1f)
                throw new IllegalArgumentException("Invalid fixture sample");
        int count = (int)Math.round(samples.length * 16000.0 / sourceRate);
        if (count < 1600 || count > 272000) throw new IllegalArgumentException("Invalid PCM size");
        short[] pcm = new short[count];
        double cutoff = Math.min(1.0, 16000.0 / sourceRate) * 0.95;
        for (int i = 0; i < count; i++) {
            double pos = i * (double)sourceRate / 16000;
            double value = 0, weight = 0;
            // Windowed sinc anti-aliasing for source rates above 16 kHz.
            if (sourceRate == 16000) value = samples[i];
            else {
                int center = (int)pos;
                for (int j = Math.max(0,center-15); j <= Math.min(samples.length-1,center+16); j++) {
                    double distance = j - pos;
                    if (Math.abs(distance) >= 16) continue;
                    double angle = Math.PI * cutoff * distance;
                    double w = (angle == 0 ? 1 : Math.sin(angle)/angle)
                            * (0.5 + 0.5*Math.cos(Math.PI*distance/16));
                    value += samples[j]*w; weight += w;
                }
                value = weight == 0 ? 0 : value/weight;
            }
            pcm[i] = (short)Math.round(Math.max(-1, Math.min(1,value))*32767);
        }
        byte[] wav = AudioClipRecorder.wav(pcm,count,16000);
        DirectAudioProbe.inspect(wav);
        return wav;
    }

    /** A known non-speech fixture: deterministic amplitude-modulated white-noise bursts,
     * or mathematically zero PCM. Not a recording and not a test of every ambient sound. */
    public static byte[] noSpeechWav(boolean noise) {
        final int samples=16000*3;
        short[] pcm=new short[samples];
        if(noise) {
            java.util.Random random=new java.util.Random(4721);
            for(int i=0;i<samples;i++) {
                // Quiet first 300 ms, then nonlinguistic bursts above the endpoint energy threshold.
                int time=i*1000/16000;
                double envelope=time<300 || time>=2100 ? 0.02 : ((time/180)%2==0?0.12:0.03);
                pcm[i]=(short)Math.round((random.nextDouble()*2-1)*32767*envelope);
            }
        }
        return AudioClipRecorder.wav(pcm,samples,16000);
    }

    /** No WER denominator exists for a fixture with zero expected words. */
    public static String noSpeechScore(String heard) {
        String output=heard==null?"":heard;
        String withoutMarker=output.replaceAll("(?i)\\[inaudible\\]","");
        int falseWords=words(withoutMarker).length;
        return falseWords==0?"Sin palabras inventadas (abstención)"
                : falseWords+" palabras sin fuente de habla; falsa percepción";
    }

    /** Word-error count for display only; original model output is preserved separately. */
    public static String score(String expected, String heard) {
        if(expected==null || expected.trim().isEmpty())return noSpeechScore(heard);
        String[] a = words(expected), b = words(heard);
        int[] row = new int[b.length+1];
        for (int j=0;j<=b.length;j++) row[j]=j;
        for(int i=1;i<=a.length;i++) {
            int diagonal=row[0]; row[0]=i;
            for(int j=1;j<=b.length;j++) {
                int old=row[j];
                row[j]=Math.min(Math.min(row[j]+1,row[j-1]+1),diagonal+(a[i-1].equals(b[j-1])?0:1));
                diagonal=old;
            }
        }
        int errors=row[b.length];
        return String.format(Locale.ROOT,"%d errores / %d palabras (WER %.1f%%; signos y mayúsculas ignorados)",
                errors,a.length,100.0*errors/Math.max(1,a.length));
    }
    private static String[] words(String text) {
        String normalized=Normalizer.normalize(text,Normalizer.Form.NFC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{M}\\p{N}]+"," ").trim();
        return normalized.isEmpty()?new String[0]:normalized.split(" +");
    }
}
