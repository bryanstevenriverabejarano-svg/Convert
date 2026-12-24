package salve.core.mind;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.text.Normalizer;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;
import salve.core.text.FastText;

/**
 * Cuánto está cada persona en su vida: cuántas veces ha hablado con ella o de ella, y cuándo fue la
 * última. Con quien habla a diario (Bryan) pesa más que alguien mencionado una vez hace meses, y sus
 * recuerdos con esa persona salen antes cuando dos se parecen igual a la pregunta.
 */
public final class PersonFamiliarity {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[^\\p{L}0-9]+");

    static final class Entry {
        String name;
        long mentions;
        long lastAt;
    }

    private static final Gson GSON = new Gson();
    /** A partir de unas 60 conversaciones ya es de las personas más cercanas. */
    private static final double SATURATION = Math.log1p(60);
    private static final double FADE_DAYS = 45;
    private final SelfModelJournal.Store store;
    private final LongSupplier clock;
    private Map<String, Entry> people;
    private boolean readOnly;
    private long observedClock;

    public PersonFamiliarity(SelfModelJournal.Store store, LongSupplier clock) {
        this.store = store; this.clock = clock;
        observedClock=clock.getAsLong();
        try {
            String raw=store.read();people=raw==null?new LinkedHashMap<>():decode(raw);
            if(!valid(people))throw new IllegalArgumentException("Registro no verificable");
        }catch(Exception damaged){people=new LinkedHashMap<>();readOnly=true;}
    }

    /** Una conversación con ella o una mención suya. */
    public synchronized void saw(String name) { record(name); }
    private boolean record(String name){
        if(!writable())return false;
        String key=key(name);if(key.length()<3||key.length()>80)return false;
        Map<String,Entry> next=copy(people);Entry e=next.get(key);
        if(e==null){e=new Entry();e.name=firstName(name);next.put(key,e);}
        if(e.mentions<Long.MAX_VALUE)e.mentions++;
        e.lastAt=observedClock;return commit(next);
    }

    /**
     * Personas conocidas que aparecen en el mensaje (por su primer nombre, palabra entera).
     * @return cuántas se contaron
     */
    public synchronized int sawIn(String text, Collection<String> knownNames) {
        if (!writable() || text == null || knownNames == null) return 0;
        String t = " " + REGEX_1.matcher(normalize(text)).replaceAll(" ") + " ";
        int n = 0;
        for (String name : knownNames) {
            String k = key(name);
            if (k.length() >= 3 && t.contains(" " + k + " ")) { if(record(name))n++; }
        }
        return n;
    }

    /** 0..1: más conversaciones y más recientes, más peso. */
    public synchronized double weight(String name) {
        if(!writable())return 0;
        Entry e = people.get(key(name));
        return e == null ? 0 : weight(e, clock.getAsLong());
    }

    /** Todas, nombre normalizado → peso, para ordenar recuerdos. */
    public synchronized Map<String, Double> weights() {
        long now = clock.getAsLong();
        Map<String, Double> out = new HashMap<>();
        if(!writable())return out;
        for (Map.Entry<String, Entry> e : people.entrySet()) out.put(e.getKey(), weight(e.getValue(), now));
        return out;
    }

    /** Los nombres más habituales ahora mismo (peso > 0.2), de más a menos. */
    public synchronized java.util.List<String> closest(int max) {
        long now = clock.getAsLong();
        if(!writable())return java.util.Collections.emptyList();
        java.util.List<Entry> all = new java.util.ArrayList<>(people.values());
        all.removeIf(e -> e == null || weight(e, now) <= 0.2);
        all.sort((a, b) -> Double.compare(weight(b, now), weight(a, now)));
        java.util.List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < Math.min(max, all.size()); i++) out.add(all.get(i).name);
        return out;
    }

    public synchronized long mentions(String name) {
        if(!writable())return 0;
        Entry e = people.get(key(name));
        return e == null ? 0 : e.mentions;
    }

    /** Une la copia de pCloud (tras reinstalar no empieza de cero): se queda con lo mayor. */
    public synchronized boolean mergeFrom(String remoteJson) {
        if(!writable())return false;
        Map<String, Entry> r;
        try { r=decode(remoteJson); }
        catch (RuntimeException damaged) { return false; }
        if (!valid(r)) return false;
        Map<String,Entry> next=copy(people);
        boolean changed = false;
        for (Map.Entry<String, Entry> e : r.entrySet()) {
            if (e.getValue() == null) continue;
            Entry mine = next.get(e.getKey());
            if (mine == null) { next.put(e.getKey(), e.getValue()); changed = true; continue; }
            if (e.getValue().mentions > mine.mentions) { mine.mentions = e.getValue().mentions; changed = true; }
            if (e.getValue().lastAt > mine.lastAt) { mine.lastAt = e.getValue().lastAt; changed = true; }
        }
        return changed&&commit(next);
    }

    public synchronized String json() { return writable()?GSON.toJson(people):null; }

    private boolean valid(Map<String,Entry> map){
        if(map==null||map.size()>5000)return false;long now=clock.getAsLong();
        for(Map.Entry<String,Entry> row:map.entrySet()){Entry e=row.getValue();
            if(e==null||e.name==null||e.name.length()>80||row.getKey()==null||row.getKey().length()<3||!row.getKey().equals(key(e.name))
                    ||e.mentions<0||e.lastAt<=0||e.lastAt>now)return false;}
        return true;
    }
    private static double weight(Entry e, long now) {
        if(e==null||e.mentions<0||e.lastAt>now)return 0;
        double often = Math.min(1, Math.log1p(e.mentions) / SATURATION);
        double days = e.lastAt <= 0 ? 365 : Math.max(0, (now - e.lastAt) / 86_400_000.0);
        return often * (0.5 + 0.5 * Math.exp(-days / FADE_DAYS));
    }

    static String key(String name) { return normalize(firstName(name)); }

    private static String firstName(String name) {
        String t = name == null ? "" : name.trim();
        int space = t.indexOf(' ');
        return space < 0 ? t : t.substring(0, space);
    }

    private static String normalize(String s) {
        return FastText.foldWords(s);
    }

    private boolean writable(){long now=clock.getAsLong();if(readOnly||now<=0||now<observedClock)return false;observedClock=now;return true;}
    private static Map<String,Entry> decode(String raw){
        if(raw==null||raw.length()>1_000_000)return null;
        com.google.gson.JsonObject obj=com.google.gson.JsonParser.parseString(raw).getAsJsonObject();
        for(Map.Entry<String,com.google.gson.JsonElement> row:obj.entrySet()){
            com.google.gson.JsonObject e=row.getValue().getAsJsonObject();
            for(String key:new String[]{"mentions","lastAt"}){com.google.gson.JsonElement n=e.get(key);if(n==null||!n.isJsonPrimitive()||!n.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Dato inválido");n.getAsBigDecimal().longValueExact();}
            com.google.gson.JsonElement name=e.get("name");if(name==null||!name.isJsonPrimitive()||!name.getAsJsonPrimitive().isString())throw new IllegalArgumentException("Nombre inválido");
        }
        return GSON.fromJson(obj,new TypeToken<LinkedHashMap<String,Entry>>() {}.getType());
    }
    private static Map<String,Entry> copy(Map<String,Entry> map){return decode(GSON.toJson(map));}
    private boolean commit(Map<String,Entry> next){
        if(!writable()||!valid(next))return false;
        try{store.write(GSON.toJson(next));people=next;return true;}catch(Exception failure){readOnly=true;return false;}
    }
}
