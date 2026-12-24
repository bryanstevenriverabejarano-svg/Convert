package salve.core.voice;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.os.SystemClock;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Opt-in, bounded foreground diagnostic recorder. No PCM, microphone access,
 * cloud upload or background service. Never record secrets or prompts here.
 */
public final class VoiceLabReport {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^a-zA-Z0-9_.,:;= /-]");

    private static final int MAX_EVENTS = 500;
    private final List<Event> events = new ArrayList<>();
    private long start;
    private boolean enabled;
    private int dropped;

    private static final class Event {
        final long millis;
        final long token;
        final String category;
        final String detail;
        Event(long millis, long token, String category, String detail) {
            this.millis = millis; this.token = token;
            this.category = category; this.detail = detail;
        }
    }

    public synchronized void start() {
        start = SystemClock.elapsedRealtime();
        events.clear();
        dropped = 0;
        enabled = true;
    }

    public synchronized void stop() { enabled = false; }

    public synchronized boolean isEnabled() { return enabled; }

    /** Event codes only. Transcripts require separate explicit consent and sanitization. */
    public synchronized void event(long token, String category, String detail) {
        if (!enabled || token < 0 || !technical(category, detail)) return;
        if (events.size() >= MAX_EVENTS) { dropped++; return; }
        events.add(new Event(SystemClock.elapsedRealtime() - start, token,
                safe(category, 32), safe(detail, 600)));
    }

    private static String safe(String text, int max) {
        return text.substring(0, Math.min(max, text.length()));
    }
    static boolean technical(String category, String detail) {
        if (category == null || detail == null || detail.length()>600) return false;
        switch (category) {
            case "exam": return detail.matches("started|finished|started_by_voice|finished_by_voice");
            case "interrupt": return detail.matches("manual_button|automatic_detector");
            case "loop": return detail.matches("(NONE|LISTEN|SUBMIT|CONTINUE|WAIT|STOP) state=(STOPPED|LISTENING|THINKING|SPEAKING|COOLDOWN)");
            case "asr": return detail.matches("capture_started|error=-?[0-9]+|final_chars=[0-9]+");
            case "oidos": return detail.matches("final_chars=[0-9]+");
            case "llm": return detail.matches("reply_chars=[0-9]+ audio=(true|false)");
            case "tts": return detail.matches("started|finished completed=(true|false)");
            case "metrics": return VoiceTurnMetrics.validLogLine(detail);
            default: return false;
        }
    }

    /** Caller chooses a private destination; never exports automatically. */
    public synchronized void writePdf(File destination) throws IOException {
        if (destination == null) throw new IllegalArgumentException("destination");
        PdfDocument pdf = new PdfDocument();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(11f);
        try {
            int pageNo = 0, line = 0;
            Canvas canvas = null;
            PdfDocument.Page page = null;
            List<String> lines = new ArrayList<>();
            lines.add("SALVE VoiceLab - diagnostic report");
            lines.add("Events: " + events.size() + " | dropped: " + dropped);
            lines.add("No raw audio or conversation transcripts included.");
            lines.add("Results are observations, not proof of acoustic root cause.");
            for (Event e : events) {
                lines.add(String.format(Locale.US, "%d ms | turn %d | %s | %s",
                        e.millis, e.token, e.category, e.detail));
            }
            for (String entry : lines) {
                // Wrap at a conservative width to keep text within A4 margins.
                for (int i = 0; i < entry.length(); i += 82) {
                    if (page == null || line >= 56) {
                        if (page != null) pdf.finishPage(page);
                        page = pdf.startPage(new PdfDocument.PageInfo.Builder(595, 842, ++pageNo).create());
                        canvas = page.getCanvas();
                        line = 0;
                    }
                    canvas.drawText(entry.substring(i, Math.min(i + 82, entry.length())),
                            32, 42 + line * 13, paint);
                    line++;
                }
            }
            if (page != null) pdf.finishPage(page);
            try (FileOutputStream out = new FileOutputStream(destination)) { pdf.writeTo(out); }
        } finally { pdf.close(); }
    }
}
