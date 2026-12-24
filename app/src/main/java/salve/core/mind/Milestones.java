package salve.core.mind;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.LongSupplier;
import salve.core.text.FastText;

/**
 * Sus hitos: momentos que Bryan marca como importantes («guarda este dibujo, es el mejor que has
 * hecho») y que recuerda siempre, con la fecha y lo que él dijo. Un dibujo guardado conserva su
 * clave, así que puede volver a enseñarlo tal cual. Se le recuerdan en su modelo de sí misma.
 */
public final class Milestones {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile(".*\\b(primer|primero|primera)\\b.*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile(".*\\bescena\\b.*");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile(".*\\b(guarda|guardalo|guardala|guardame|conserva|recuerda|recuerdalo|no olvides)\\b.*\\b(dibujo|esto|este|eso|lo)\\b.*");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\b(foto|recuerdo de|mi nombre)\\b.*");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile(".*\\b(este|ese) dibujo es (muy )?(importante|especial)\\b.*");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile(".*\\bguardalo\\b.*\\b(importante|especial)\\b.*");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile(".*\\b(cuales son|que) (tus hitos|dibujos has guardado)\\b.*");
    private static final java.util.regex.Pattern REGEX_8 = java.util.regex.Pattern.compile("[a-z0-9]{2,32}( \\d{1,2}){4}");
    private static final java.util.regex.Pattern REGEX_9 = java.util.regex.Pattern.compile("[¿?¡!.,;:«»\"]+");

    public static final class Milestone {
        public long at;
        public String kind;       // "dibujo"
        public String title;      // «reloj, tijeras, cinta y un libro»
        public String note;       // «mi primer dibujo de una escena real»
        public String said;       // lo que dijo Bryan al guardarlo
        public String sceneKey;   // clave del dibujo para volver a mostrarlo
    }

    private static final Gson GSON = new Gson();
    private static final int MAX = 200;
    private static final String[] MONTHS = {"enero", "febrero", "marzo", "abril", "mayo", "junio", "julio",
            "agosto", "septiembre", "octubre", "noviembre", "diciembre"};
    private final SelfModelJournal.Store store;
    private final LongSupplier clock;
    private List<Milestone> list;
    private boolean readOnly;

    public Milestones(SelfModelJournal.Store store, LongSupplier clock) {
        this.store = store; this.clock = clock;
        try {
            String raw = store.read();
            if(raw==null){list=new ArrayList<>();return;}
            if(raw.length()>4_000_000)throw new IllegalArgumentException("Hitos fuera de límites");
            com.google.gson.JsonElement parsed=com.google.gson.JsonParser.parseString(raw);
            if(!parsed.isJsonArray()||parsed.getAsJsonArray().size()>MAX)throw new IllegalArgumentException("Hitos inválidos");
            for(com.google.gson.JsonElement element:parsed.getAsJsonArray()) {
                if(!element.isJsonObject())throw new IllegalArgumentException("Hito inválido");
                com.google.gson.JsonObject row=element.getAsJsonObject();
                com.google.gson.JsonElement at=row.get("at");
                if(at==null||!at.isJsonPrimitive()||!at.getAsJsonPrimitive().isNumber()||!at.getAsString().matches("[0-9]{1,19}"))
                    throw new IllegalArgumentException("Fecha inválida");
                for(String field:new String[]{"kind","title","note","said","sceneKey"}) {
                    com.google.gson.JsonElement value=row.get(field);
                    if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString())
                        throw new IllegalArgumentException("Hito inválido");
                }
            }
            list=GSON.fromJson(parsed,new TypeToken<ArrayList<Milestone>>(){}.getType());
            if(list==null)throw new IllegalArgumentException("Hitos inválidos");
            long latest=0,now=clock.getAsLong();
            java.util.Set<String> keys=new java.util.HashSet<>();
            for(Milestone m:list) {
                if(m==null||m.at<=0||m.at<latest||m.at>now||!"dibujo".equals(m.kind)||m.sceneKey.isEmpty()
                        ||m.sceneKey.length()>10000||!keys.add(m.sceneKey))throw new IllegalArgumentException("Hito inválido");
                latest=m.at;
            }
        } catch (Exception damaged) { list=new ArrayList<>();readOnly=true; }
    }

    /** Un archivo ausente es distinto de uno que no se pudo validar. */
    public synchronized boolean available() {
        long now=clock.getAsLong();
        return !readOnly&&now>0&&(list.isEmpty()||now>=list.get(list.size()-1).at);

    }

    /** ¿Ya hay algún dibujo guardado de este tipo (con plano de escena, o normal)? */
    public synchronized boolean hasDrawing(boolean scene) {
        if(!available())return false;
        for (Milestone m : list) if ("dibujo".equals(m.kind) && isSceneKey(m.sceneKey) == scene) return true;
        return false;
    }

    /** Guarda un dibujo como hito. Si ya estaba guardado (misma clave), no lo repite. @return el hito */
    public synchronized Milestone saveDrawing(String title, String sceneKey, String said) {return saveDrawing(title,sceneKey,said,()->true);}
    public synchronized Milestone saveDrawing(String title,String sceneKey,String said,java.util.function.BooleanSupplier permitted) {
        long at=clock.getAsLong();
        if(!available()||permitted==null||!permitted.getAsBoolean()||sceneKey==null||sceneKey.isEmpty()||sceneKey.length()>10000||at<=0||!list.isEmpty()&&at<list.get(list.size()-1).at)return null;
        for (Milestone m : list) if ("dibujo".equals(m.kind) && sceneKey != null && sceneKey.equals(m.sceneKey)) return m;
        boolean scene = isSceneKey(sceneKey);
        Milestone m = new Milestone();
        m.at = at; m.kind = "dibujo"; m.title = title == null ? "" : title.trim();
        m.sceneKey = sceneKey; m.said = said == null ? "" : clip(said.trim(), 200);
        m.note = !hasDrawing(scene) ? (scene ? "mi primer dibujo de una escena real, hecho a partir de una foto" : "mi primer dibujo guardado")
                : (scene ? "un dibujo de una escena real" : "un dibujo que Bryan quiso guardar");
        List<Milestone> next=new ArrayList<>(list);next.add(m);
        while(next.size()>MAX)next.remove(0);
        if(!available()||clock.getAsLong()<at||!permitted.getAsBoolean())return null;
        try{store.write(GSON.toJson(next));}catch(Exception failure){return null;}
        list=next;return m;
    }

    public synchronized List<Milestone> all() { return available()?Collections.unmodifiableList(new ArrayList<>(list)):Collections.emptyList(); }

    /** El dibujo guardado que encaja con la petición: el primero de escena, el primero, o el último. */
    public synchronized Milestone findDrawing(String request) {
        if(!available())return null;
        String t = normalize(request);
        List<Milestone> drawings = new ArrayList<>();
        for (Milestone m : list) if ("dibujo".equals(m.kind)) drawings.add(m);
        if (drawings.isEmpty()) return null;
        boolean first = REGEX_1.matcher(t).matches();
        boolean scene = REGEX_2.matcher(t).matches();
        if (scene) for (Milestone m : drawings) if (isSceneKey(m.sceneKey)) { if (first) return m; }
        if (scene) for (int i = drawings.size() - 1; i >= 0; i--) if (isSceneKey(drawings.get(i).sceneKey)) return drawings.get(i);
        // Por nombre: «tu dibujo del reloj».
        for (int i = drawings.size() - 1; i >= 0; i--) {
            Milestone m = drawings.get(i);
            for (String w : normalize(m.title).split("[^a-z0-9ñ]+")) if (w.length() >= 4 && t.contains(w)) return m;
        }
        return first ? drawings.get(0) : drawings.get(drawings.size() - 1);
    }

    /** Para su modelo de sí misma (lo tiene presente en la conversación). Vacío si no hay hitos. */
    public synchronized String forPrompt(int max) {
        if (!available() || list.isEmpty()) return "";
        StringBuilder b = new StringBuilder("MIS_HITOS (momentos que Bryan marcó como importantes; recuérdalos como tuyos): ");
        int from = Math.max(0, list.size() - max);
        for (int i = from; i < list.size(); i++) {
            Milestone m = list.get(i);
            b.append(i == from ? "" : "; ").append(date(m.at)).append(": ").append(m.note).append(" («").append(clip(m.title, 50)).append("»)")
                    .append(m.said.isEmpty() ? "" : ", Bryan dijo: «" + clip(m.said, 80) + "»");
        }
        return b.append('.').toString();
    }

    /** Lo que dice al guardarlo, en primera persona. */
    public static String confirmation(Milestone m) {
        return "Guardado como uno de mis hitos: " + m.note + " («" + m.title + "»), el " + date(m.at)
                + ". Guardar el hito no garantiza que todas las piezas sigan disponibles: pídeme «enséñame "
                + (m.note.startsWith("mi primer dibujo de una escena") ? "mi primer dibujo de una escena" : "ese dibujo") + "».";
    }

    // ── Frases ───────────────────────────────────────────────────────────────

    /** «Guarda este dibujo», «guárdalo, es importante», «este dibujo es importante», «recuerda este dibujo»… */
    public static boolean asksToSaveDrawing(String input) {
        if(!FamilyFacts.plainDeclaration(input))return false;
        String t = normalize(input);
        return t.length() < 220 && (REGEX_3.matcher(t).matches()
                && !REGEX_4.matcher(t).matches()
                || REGEX_6.matcher(t).matches());
    }

    /** «Enséñame tu primer dibujo de escena», «muéstrame tus dibujos guardados», «tus hitos»… */
    public static boolean asksToShowDrawing(String input) {
        String t = normalize(input);
        return t.matches(".*\\b(ensename|muestrame|enseñame|vuelve a ensenar|ensenarme|ver)\\b.*\\b(primer dibujo|dibujos? guardados?|dibujo importante|"
                + "tus hitos|tu hito|dibujo de (la|una) escena|mejor dibujo)\\b.*")
                || REGEX_7.matcher(t).matches();
    }

    /** Una clave de dibujo con plano («taza 62 50 72 66+…»): un dibujo de una escena real. */
    static boolean isSceneKey(String key) {
        return key != null && REGEX_8.matcher(key.split("\\+")[0].trim()).matches();
    }

    static String date(long ms) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Europe/Madrid"));
        c.setTimeInMillis(ms);
        return c.get(Calendar.DAY_OF_MONTH) + " de " + MONTHS[c.get(Calendar.MONTH)] + " de " + c.get(Calendar.YEAR);
    }

    private static String clip(String s, int max) {
        String t = s == null ? "" : FastText.collapseSpaces(s).trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    static String normalize(String s) {
        return FastText.foldWords(s, REGEX_9);
    }

}
