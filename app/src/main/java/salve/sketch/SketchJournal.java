package salve.sketch;

import com.google.gson.Gson;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Diario de dibujo de Salve: para cada cosa que dibuja guarda cómo la entiende (su {@link VisualConcept}),
 * de dónde sacó las líneas (referencia, foto, dibujo de Bryan o formas propias), qué vio al mirar su
 * propio dibujo y qué le dijo Bryan. Con esto puede contestar «¿por qué lo dibujaste así?» con hechos
 * y, al mejorar un dibujo, no repite la misma referencia.
 *
 * Lo escribe sólo el código que dibuja; el modelo no puede añadir entradas. files/sketch/journal.json.
 */
public final class SketchJournal {
    public static final class Attempt {
        public long at;
        /** "web", "model", "photo", "hand" o "builtin". */
        public String source;
        /** Cómo lo hizo, en primera persona y con datos. */
        public String how;
        /** Binds factual notes to the geometry actually displayed; old entries remain unlinked. */
        public String drawingFingerprint;
        public String reference, referenceUrl;
        /** Lo que vio al mirar su propio dibujo (si el modelo tiene visión). */
        public String selfCheck;
        /** Lo que Bryan pidió («con más detalle, otra pose»). */
        public String wish;
    }

    static final class Subject {
        String name;
        String english, kind, pose;
        List<String[]> parts = new ArrayList<>();
        List<Attempt> attempts = new ArrayList<>();
        List<String> feedback = new ArrayList<>();
        List<String> usedReferences = new ArrayList<>();
    }

    static final class State {
        int version = 1;
        Map<String, Subject> subjects = new LinkedHashMap<>();
    }

    private static final Gson GSON = new Gson();
    public static final int MAX_SUBJECTS = 120, MAX_ATTEMPTS = 6, MAX_FEEDBACK = 4, MAX_REFS = 16;
    private final File file;
    private final java.util.function.BooleanSupplier access;
    private State state;
    private boolean readOnly;
    private static final long MAX_BYTES = 4_000_000L;

    public SketchJournal(File directory) { this(directory, () -> true); }
    public SketchJournal(File directory, java.util.function.BooleanSupplier access) { this.file = new File(directory, "journal.json"); this.access = access; }
    private boolean allowed() { try { return access != null && access.getAsBoolean(); } catch (RuntimeException revoked) { return false; } }

    public static String key(String name) {
        return LearnedSketches.slug(SketchLibrary.normalize(LearnedSketches.stripArticle(LearnedSketches.displayName(name))));
    }

    private State state() {
        if (!allowed()) { state = null; readOnly = true; return new State(); }
        if (state != null) return state;
        readOnly = false;
        try {
            if (file.exists()) {
                if (!file.isFile() || Files.size(file.toPath()) > MAX_BYTES) throw new IOException("Diario inválido");
                com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
                if (!root.has("version") || !"1".equals(root.get("version").getAsString())) throw new IOException("Versión desconocida");
                state = GSON.fromJson(root, State.class);
                if (state == null || state.subjects == null || state.subjects.size() > MAX_SUBJECTS) throw new IOException("Diario inválido");
                for (Subject subject : state.subjects.values()) if (subject == null || subject.parts == null || subject.attempts == null || subject.feedback == null || subject.usedReferences == null
                    || subject.parts.size() > 8 || subject.attempts.size() > MAX_ATTEMPTS || subject.feedback.size() > MAX_FEEDBACK || subject.usedReferences.size() > MAX_REFS
                    || subject.attempts.contains(null) || subject.feedback.contains(null) || subject.usedReferences.contains(null)) throw new IOException("Entrada dañada");
            }
        } catch (IOException | RuntimeException damaged) { state = null; readOnly = true; }
        if (state == null) state = new State();
        return state;
    }

    private static String canonicalName(String name) { return SketchLibrary.normalize(LearnedSketches.stripArticle(LearnedSketches.displayName(name))); }

    private Subject subject(String name, boolean create) {
        String k = key(name);
        Subject s = state().subjects.get(k);
        if (s != null && !canonicalName(name).equals(canonicalName(s.name))) return null;
        if (s == null && create) {
            if (state().subjects.size() >= MAX_SUBJECTS) return null;
            s = new Subject();
            s.name = LearnedSketches.displayName(name);
            state().subjects.put(k, s);
        }
        if (s != null) {
            if (s.parts == null) s.parts = new ArrayList<>();
            if (s.attempts == null) s.attempts = new ArrayList<>();
            if (s.feedback == null) s.feedback = new ArrayList<>();
            if (s.usedReferences == null) s.usedReferences = new ArrayList<>();
        }
        return s;
    }

    public synchronized VisualConcept concept(String name) {
        Subject s = subject(name, false);
        if (s == null || s.parts.isEmpty()) return null;
        List<VisualConcept.Part> parts = new ArrayList<>();
        for (String[] p : s.parts) if (p != null && p.length == 2) parts.add(new VisualConcept.Part(p[0], p[1]));
        return new VisualConcept(s.name, s.english, s.kind, s.pose, parts);
    }

    public synchronized boolean saveConcept(VisualConcept c) {
        if (c == null || c.subject.isEmpty() || !c.isUsable() || !beginWrite()) return false;
        Subject s = subject(c.subject, true);
        if (s == null) return false;
        s.english = c.english; s.kind = c.kind; s.pose = c.pose;
        s.parts.clear();
        for (VisualConcept.Part p : c.parts) s.parts.add(new String[]{p.name, p.shape});
        return save();
    }

    public synchronized boolean record(String name, Attempt a) {
        if (a == null || name == null || name.trim().isEmpty() || (a.how != null && a.how.length() > 8_000) || !beginWrite()) return false;
        a = copy(a);
        Subject s = subject(name, true);
        if (s == null) return false;
        if (a.at == 0) a.at = System.currentTimeMillis();
        s.attempts.add(a);
        while (s.attempts.size() > MAX_ATTEMPTS) s.attempts.remove(0);
        if (a.referenceUrl != null && !a.referenceUrl.isEmpty() && !s.usedReferences.contains(a.referenceUrl)) {
            s.usedReferences.add(a.referenceUrl);
            while (s.usedReferences.size() > MAX_REFS) s.usedReferences.remove(0);
        }
        return save();
    }

    /** Lo que Bryan opinó de su dibujo («no se parece a un gorila»). */
    public synchronized boolean feedback(String name, String said) {
        String t = VisualConcept.clip(said, 160);
        if (t.isEmpty() || name == null || name.trim().isEmpty() || !beginWrite()) return false;
        Subject s = subject(name, true);
        if (s == null) return false;
        s.feedback.add(t);
        while (s.feedback.size() > MAX_FEEDBACK) s.feedback.remove(0);
        return save();
    }

    public synchronized List<String> usedReferences(String name) {
        Subject s = subject(name, false);
        return s == null ? new ArrayList<>() : new ArrayList<>(s.usedReferences);
    }

    public synchronized Attempt latest(String name) {
        Subject s = subject(name, false);
        return s == null || s.attempts.isEmpty() ? null : copy(s.attempts.get(s.attempts.size() - 1));
    }

    /**
     * Por qué su dibujo es como es: datos de su diario, en primera persona. Vacío si no sabe nada de él.
     */
    public synchronized String explain(String name) {
        Subject s = subject(name, false);
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        Attempt last = s.attempts.isEmpty() ? null : s.attempts.get(s.attempts.size() - 1);
        if (last != null) {
            b.append("Cómo hice el último «").append(s.name).append("»: ").append(last.how == null ? "" : last.how);
            if (last.reference != null && !last.reference.isEmpty()) b.append(" Referencia: «").append(last.reference).append("».");
            if (last.wish != null && !last.wish.isEmpty()) b.append(" Bryan pidió: ").append(last.wish).append('.');
            if (last.selfCheck != null && !last.selfCheck.isEmpty()) b.append(" Al mirarlo: ").append(last.selfCheck);
        }
        VisualConcept c = concept(name);
        if (c != null) b.append(" Cómo lo entiendo: ").append(c.summary()).append('.');
        if (s.attempts.size() > 1) {
            b.append(" Intentos anteriores: ");
            for (int i = s.attempts.size() - 2, n = 0; i >= 0 && n < 2; i--, n++)
                b.append(n == 0 ? "" : "; ").append(sourceLabel(s.attempts.get(i).source));
            b.append('.');
        }
        if (!s.feedback.isEmpty()) b.append(" Bryan me dijo: «").append(String.join("», «", s.feedback)).append("».");
        return b.toString().trim();
    }

    public static String sourceLabel(String source) {
        if (source == null) return "procedencia no confirmada";
        switch (source) {
            case "web": return "a partir de una imagen de referencia de internet";
            case "model": return "compuesto por mí con formas geométricas";
            case "photo": return "trazado de una foto";
            case "hand": return "copiado del dibujo a mano de Bryan";
            case "builtin": return "de mi repertorio de serie";
            default: return "procedencia no confirmada";
        }
    }

    private boolean beginWrite() { state = null; state(); return allowed() && !readOnly; }

    private static Attempt copy(Attempt a) {
        Attempt b = new Attempt(); b.at = a.at; b.source = VisualConcept.clip(a.source, 24);
        b.how = a.how; b.reference = VisualConcept.clip(a.reference, 160);
        b.referenceUrl = VisualConcept.clip(a.referenceUrl, 2048); b.selfCheck = VisualConcept.clip(a.selfCheck, 400);
        b.wish = VisualConcept.clip(a.wish, 160);
        b.drawingFingerprint = a.drawingFingerprint != null && a.drawingFingerprint.matches("[0-9a-f]{64}") ? a.drawingFingerprint : null;
        return b;
    }
    private boolean save() {
        File tmp = null;
        try {
            if (!allowed()) throw new IOException("Acceso privado no vigente");
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("Directorio no creado");
            tmp = new File(dir, file.getName() + ".tmp");
            byte[] data = GSON.toJson(state()).getBytes(StandardCharsets.UTF_8);
            if (data.length > MAX_BYTES) throw new IOException("Diario excede límite");
            if (!allowed()) throw new IOException("Acceso privado no vigente");
            Files.write(tmp.toPath(), data);
            if (!allowed()) throw new IOException("Acceso privado no vigente");
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException | RuntimeException ignored) { state = null; return false; }
        finally { if (tmp != null) try { Files.deleteIfExists(tmp.toPath()); } catch (IOException ignored) { } }
    }
}
