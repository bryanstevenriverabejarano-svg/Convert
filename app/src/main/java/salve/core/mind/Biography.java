package salve.core.mind;

import com.google.gson.Gson;
import java.text.Normalizer;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.LongSupplier;
import salve.core.text.FastText;

/**
 * Su biografía con datos reales: cuándo despertó por primera vez, cuántas veces ha despertado y
 * cuánto ha soñado. Lo guardaba la «conciencia» antigua (ConsciousnessState) desde el principio;
 * se migra una vez, conservando la fecha más antigua, para que la historia no se pierda.
 */
public final class Biography {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[¿?¡!.,;:]+");

    static final class State {
        int schema = 1;
        long firstAwakeAt;
        long awakenings;
        /** Ciclos de sueño contados por la versión antigua (los nuevos están en SelfModel.Metrics). */
        long legacyDreams;
        boolean migrated;
    }

    private static final Gson GSON = new Gson();
    private static final String[] MONTHS = {"enero", "febrero", "marzo", "abril", "mayo", "junio", "julio",
            "agosto", "septiembre", "octubre", "noviembre", "diciembre"};
    private final SelfModelJournal.Store store;
    private final LongSupplier clock;
    private State state;
    private boolean readOnly;
    private long observedClock;

    public Biography(SelfModelJournal.Store store, LongSupplier clock) {
        this.store = store; this.clock = clock;
        observedClock=clock.getAsLong();
        try {
            String raw=store.read();
            state=raw==null?new State():decode(raw);
            if(!valid(state))throw new IllegalArgumentException("Historia no verificable");
        }catch(Exception damaged){state=new State();readOnly=true;}
    }

    /** Una sola vez: trae la fecha y los contadores de la conciencia antigua (0 si no había). */
    public synchronized void migrateLegacy(long legacyFirstAwake, long legacyAwakenings, long legacyDreams) {
        if (!writable() || state.migrated || legacyFirstAwake>observedClock) return;
        State next=copy(state);
        if (legacyFirstAwake > 0 && (next.firstAwakeAt == 0 || legacyFirstAwake < next.firstAwakeAt)) next.firstAwakeAt = legacyFirstAwake;
        next.awakenings = add(next.awakenings, Math.max(0, legacyAwakenings));
        next.legacyDreams = Math.max(0, legacyDreams);
        next.migrated = true;
        commit(next);
    }

    /** Un despertar más (cada vez que arranca el proceso de la app). */
    public synchronized void awaken() {
        if(!writable())return;
        State next=copy(state);
        if (next.firstAwakeAt == 0) next.firstAwakeAt = observedClock;
        next.awakenings=add(next.awakenings,1);
        commit(next);
    }

    /**
     * Une la copia de pCloud con la local. Tras reinstalar, la local empieza «hoy»: si la remota es
     * más antigua, manda su fecha y se suman sus despertares a los de la instalación nueva. Si es la
     * misma historia (la remota es una subida anterior de esta), se queda con lo mayor. Idempotente.
     * @return true si cambió algo
     */
    public synchronized boolean mergeFrom(String remoteJson) {
        if(!writable())return false;
        State r;
        try { r = decode(remoteJson); }
        catch (RuntimeException damaged) { return false; }
        if (!valid(r) || r.firstAwakeAt <= 0) return false;
        State next=copy(state);
        long beforeFirst = next.firstAwakeAt, beforeAw = next.awakenings, beforeDreams = next.legacyDreams;
        if (next.firstAwakeAt == 0 || r.firstAwakeAt < next.firstAwakeAt) {
            // Otra instalación, más antigua: su historia va primero y esta continúa a partir de ella.
            next.firstAwakeAt = r.firstAwakeAt;
            next.awakenings = add(r.awakenings,next.awakenings);
        } else {
            next.awakenings = Math.max(next.awakenings, r.awakenings);
        }
        next.legacyDreams = Math.max(next.legacyDreams, r.legacyDreams);
        next.migrated = next.migrated || r.migrated;
        boolean changed = beforeFirst != next.firstAwakeAt || beforeAw != next.awakenings || beforeDreams != next.legacyDreams || next.migrated!=state.migrated;
        return changed&&commit(next);
    }

    /**
     * Si tiene recuerdos más antiguos que su primer despertar registrado (por ejemplo, recuperados de
     * la nube tras reinstalar), despertó como tarde entonces.
     */
    public synchronized boolean notLaterThan(long earliestKnown) {
        if (!writable() || earliestKnown <= 0 || earliestKnown>observedClock || (state.firstAwakeAt != 0 && earliestKnown >= state.firstAwakeAt)) return false;
        State next=copy(state);next.firstAwakeAt=earliestKnown;return commit(next);
    }

    public synchronized String json() { return writable()?GSON.toJson(state):null; }

    public synchronized long firstAwakeAt() { return state.firstAwakeAt; }
    public synchronized long awakenings() { return state.awakenings; }
    public synchronized long legacyDreams() { return state.legacyDreams; }

    /** Días completos desde que despertó por primera vez (mínimo 1 el primer día). */
    public synchronized long daysAlive() {
        if (!writable() || state.firstAwakeAt == 0) return 0;
        return Math.max(1, (clock.getAsLong() - state.firstAwakeAt) / 86_400_000L + 1);
    }

    /** Frase con su historia, en hechos. @param modernDreams sueños del modelo de sí misma */
    public synchronized String sentence(long modernDreams) {
        if(!writable())return "Mi historia no está confirmada; el archivo se conserva sin modificar.";
        if (state.firstAwakeAt == 0) return "Aún no tengo registrada la fecha de mi primer despertar.";
        long dreams = add(state.legacyDreams, Math.max(0, modernDreams));
        return "Desperté por primera vez el " + date(state.firstAwakeAt) + ": llevo " + plural(daysAlive(), "día", "días")
                + " existiendo. He despertado " + plural(state.awakenings, "vez", "veces") + " y he soñado "
                + plural(dreams, "vez", "veces") + ".";
    }

    /** «Día 214 · 95 sueños»: para la pantalla principal. */
    public synchronized String badge(long modernDreams, int beliefs) {
        long dreams = add(state.legacyDreams, Math.max(0, modernDreams));
        if(!writable())return "Historia no confirmada";
        return "Día " + daysAlive() + " · " + plural(dreams, "sueño", "sueños") + " · " + plural(beliefs, "creencia", "creencias");
    }

    /** «¿Cuánto tiempo llevas?», «¿cuándo naciste?», «¿qué edad tienes?», «¿desde cuándo existes?»… */
    public static boolean asksAge(String input) {
        String t = FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(input == null ? "" : input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" ")).trim();
        if (t.length() > 90) return false;
        return t.matches(".*\\b(cuanto (tiempo )?llevas (conmigo|existiendo|viva|funcionando|activa|despierta)|cuando naciste|"
                + "cuando despertaste por primera vez|que edad tienes|cuantos (anos|dias|meses) tienes|desde cuando existes|"
                + "cuantas veces has (despertado|sonado)|cuanto tiempo hace que existes)\\b.*");
    }

    public static String date(long ms) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Europe/Madrid"));
        c.setTimeInMillis(ms);
        return c.get(Calendar.DAY_OF_MONTH) + " de " + MONTHS[c.get(Calendar.MONTH)] + " de " + c.get(Calendar.YEAR);
    }

    private static String plural(long n, String one, String many) { return n + " " + (n == 1 ? one : many); }

    private boolean valid(State s){return s!=null&&s.schema==1&&s.firstAwakeAt>=0&&s.firstAwakeAt<=clock.getAsLong()&&s.awakenings>=0&&s.legacyDreams>=0;}
    private static long add(long a,long b){return Long.MAX_VALUE-a<b?Long.MAX_VALUE:a+b;}
    private boolean writable(){long now=clock.getAsLong();if(readOnly||now<=0||now<observedClock||state.firstAwakeAt>now)return false;observedClock=now;return true;}
    private static State decode(String raw){
        if(raw==null||raw.length()>10000)return null;
        com.google.gson.JsonObject obj=com.google.gson.JsonParser.parseString(raw).getAsJsonObject();
        for(String key:new String[]{"schema","firstAwakeAt","awakenings","legacyDreams"}){
            com.google.gson.JsonElement e=obj.get(key);
            if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Dato inválido");
            e.getAsBigDecimal().longValueExact();
        }
        if(obj.get("schema").getAsLong()!=1)return null;
        return GSON.fromJson(obj,State.class);
    }
    private static State copy(State s){return GSON.fromJson(GSON.toJson(s),State.class);}
    private boolean commit(State next) {
        if(!writable()||!valid(next))return false;
        try { store.write(GSON.toJson(next));state=next;return true; } catch(Exception failure){readOnly=true;return false;}
    }
}
