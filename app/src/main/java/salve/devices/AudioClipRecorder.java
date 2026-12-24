package salve.devices;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.io.ByteArrayOutputStream;
import java.util.function.BooleanSupplier;

/**
 * Graba unos segundos del micrófono (16 kHz, mono, 16 bits: lo que esperan los oídos de Gemma 4) y
 * los devuelve como WAV en memoria. No guarda nada en disco.
 */
public final class AudioClipRecorder {
    public static final int SAMPLE_RATE = 16_000;

    private AudioClipRecorder() { }

    /** @throws SecurityException sin permiso de micrófono; IllegalStateException si el micro está ocupado. */
    public static byte[] record(int seconds, BooleanSupplier cancelled) {
        if (seconds < 1 || seconds > 30 || cancelled == null) throw new IllegalArgumentException("Captura inválida");
        if (cancelled.getAsBoolean()) return null;
        int min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) throw new IllegalStateException("Este móvil no deja grabar a 16 kHz");
        AudioRecord recorder = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, SAMPLE_RATE));
        short[] pcm = new short[SAMPLE_RATE * seconds];
        short[] chunk = new short[SAMPLE_RATE / 10];
        try {
            if (cancelled.getAsBoolean()) return null;
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED)
                throw new IllegalStateException("El micrófono está ocupado");
            recorder.startRecording();
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                throw new IllegalStateException("El micrófono está ocupado");
            int filled = 0;
            long deadline = android.os.SystemClock.elapsedRealtime() + seconds * 1000L + 1500L;
            while (filled < pcm.length && android.os.SystemClock.elapsedRealtime() < deadline) {
                if (cancelled.getAsBoolean()) return null;
                int read = recorder.read(chunk, 0, Math.min(chunk.length, pcm.length - filled), AudioRecord.READ_NON_BLOCKING);
                if (cancelled.getAsBoolean()) return null;
                if (read < 0 || read > chunk.length || read > pcm.length - filled)
                    throw new IllegalStateException("Lectura del micrófono no válida");
                if (read == 0) { android.os.SystemClock.sleep(10); continue; }
                System.arraycopy(chunk, 0, pcm, filled, read);
                filled += read;
            }
            if (cancelled.getAsBoolean()) return null;
            if (filled != pcm.length) throw new IllegalStateException("La captura del micrófono quedó incompleta");
            byte[] result = wav(pcm, filled, SAMPLE_RATE);
            if (cancelled.getAsBoolean()) { java.util.Arrays.fill(result, (byte)0); return null; }
            return result;
        } finally {
            java.util.Arrays.fill(pcm, (short)0);
            java.util.Arrays.fill(chunk, (short)0);
            try { recorder.stop(); } catch (IllegalStateException notStarted) { }
            recorder.release();
        }
    }

    /** WAV PCM 16 bits mono. Puro: probado en la JVM. */
    public static byte[] wav(short[] pcm, int samples, int rate) {
        if (pcm == null || rate != SAMPLE_RATE || samples < 1
                || samples > pcm.length || samples > SAMPLE_RATE * 30)
            throw new IllegalArgumentException("PCM fuera de límites");
        int data = samples * 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + data);
        writeAscii(out, "RIFF"); writeInt(out, 36 + data); writeAscii(out, "WAVE");
        writeAscii(out, "fmt "); writeInt(out, 16); writeShort(out, 1); writeShort(out, 1);
        writeInt(out, rate); writeInt(out, rate * 2); writeShort(out, 2); writeShort(out, 16);
        writeAscii(out, "data"); writeInt(out, data);
        for (int i = 0; i < samples; i++) writeShort(out, pcm[i]);
        return out.toByteArray();
    }

    private static void writeAscii(ByteArrayOutputStream out, String s) { for (char c : s.toCharArray()) out.write(c); }
    private static void writeInt(ByteArrayOutputStream out, int v) {
        out.write(v); out.write(v >>> 8); out.write(v >>> 16); out.write(v >>> 24);
    }
    private static void writeShort(ByteArrayOutputStream out, int v) { out.write(v); out.write(v >>> 8); }
}
