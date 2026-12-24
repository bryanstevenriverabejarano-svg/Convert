package salve.core.reading;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import salve.core.mind.SelfModelJournal;

/** Locally indexed works. Only a verified metadata commit becomes visible or successful. */
public final class StoryShelf {
    public static final String FILE = "stories.json";
    public static final class Story {
        public long at;
        public String id, title, summary, moral, file, coverage;
        public List<String> characters = new ArrayList<>(), places = new ArrayList<>(), scenes = new ArrayList<>();
        public boolean told;
        public List<String> earlier = new ArrayList<>();
        public int versions() { return 1 + (earlier == null ? 0 : earlier.size()); }
    }
    private static final Gson GSON = new Gson();
    private static final int MAX = 300;
    private final SelfModelJournal.Store store;
    private final LongSupplier clock;
    private List<Story> list = new ArrayList<>();
    private boolean available = true;
    private String committedRaw;

    public StoryShelf(SelfModelJournal.Store store, LongSupplier clock) {
        this.store = store; this.clock = clock;
        try {
            committedRaw = store.read();
            if (committedRaw != null) {
                List<Story> loaded = GSON.fromJson(committedRaw, new TypeToken<ArrayList<Story>>() {}.getType());
                if (loaded == null || loaded.size() > MAX) throw new IllegalArgumentException("Invalid shelf");
                java.util.Set<String> ids = new java.util.HashSet<>();
                for (int i = 0; i < loaded.size(); i++) {
                    Story s = loaded.get(i);
                    if (s == null || !validTitle(s.title) || s.file != null && !validFile(s.file)) throw new IllegalArgumentException("Invalid story");
                    if (s.id == null || s.id.trim().isEmpty())
                        s.id = UUID.nameUUIDFromBytes((i + "|" + s.file + "|" + s.at).getBytes(StandardCharsets.UTF_8)).toString();
                    if (!ids.add(s.id)) throw new IllegalArgumentException("Duplicate story ID");
                    if (s.characters == null) s.characters = new ArrayList<>();
                    if (s.places == null) s.places = new ArrayList<>();
                    if (s.scenes == null) s.scenes = new ArrayList<>();
                    if (s.earlier == null) s.earlier = new ArrayList<>();
                    java.util.Set<String> files = new java.util.HashSet<>();
                    if (s.file != null) files.add(s.file);
                    if (s.earlier.size() > MAX) throw new IllegalArgumentException("Invalid story versions");
                    for (String earlier : s.earlier)
                        if (!validFile(earlier) || !files.add(earlier))
                            throw new IllegalArgumentException("Invalid story version path");
                }
                list = loaded;
            }
        } catch (Exception damaged) { available = false; }
    }

    /** Corruption is not an empty library, and must never be overwritten automatically. */
    public synchronized boolean available() {
        if (available) {
            try { if (!java.util.Objects.equals(committedRaw, store.read())) available=false; }
            catch (Exception unavailable) { available=false; }
            if (!available) list = new ArrayList<>();
        }
        return available;
    }

    /** New work: a title is not a unique identifier. */
    public synchronized Story add(DocumentReading.Analysis a, String file) { return add(a,file,()->true); }
    public synchronized Story add(DocumentReading.Analysis a, String file, BooleanSupplier current) {
        if (a == null || a.mode != DocumentReading.Mode.STORY || !a.usable() || !a.isStructured() || !validTitle(a.title) || !validFile(file)) return null;
        List<Story> next = copyList();
        if (next.size() >= MAX) return null;
        Story s = new Story(); s.id = UUID.randomUUID().toString(); s.at = clock.getAsLong();
        s.title = a.title; s.summary = a.summary; s.moral = a.moral; s.file = file; s.coverage = a.coverage();
        s.characters.addAll(a.characters); s.places.addAll(a.places); s.scenes.addAll(a.scenes);
        next.add(s);
        return commit(next,current) ? copy(s) : null;
    }

    public synchronized Story addTold(String title, String summary, String file) { return addTold(title,summary,file,()->true); }
    public synchronized Story addTold(String title, String summary, String file, BooleanSupplier current) {
        if (!validTitle(title) || !validFile(file) || summary == null || summary.trim().isEmpty()) return null;
        List<Story> next = copyList();
        if (next.size() >= MAX) return null;
        Story s = new Story(); s.id = UUID.randomUUID().toString(); s.at = clock.getAsLong(); s.title = title.trim();
        s.summary = summary; s.moral = ""; s.file = file; s.told = true;
        next.add(s);
        return commit(next,current) ? copy(s) : null;
    }

    /** Version only when the caller identifies the work; same-title works otherwise remain independent. */
    public synchronized Story addToldVersion(String id, String summary, String file) {
        if (!validFile(file) || summary == null || summary.trim().isEmpty()) return null;
        List<Story> next = copyList();
        Story s = byId(next,id);
        if (s == null || !s.told || file.equals(s.file) || s.earlier.contains(file)
                || s.earlier.size() >= MAX) return null;
        s.earlier.add(s.file); s.file = file; s.summary = summary; s.at = clock.getAsLong();
        return commit(next,()->true) ? copy(s) : null;
    }

    public synchronized boolean rename(Story story, String title) { return rename(story,title,()->true); }
    public synchronized boolean rename(Story story, String title, BooleanSupplier current) {
        if (story == null || !validTitle(title)) return false;
        List<Story> next = copyList(); Story s = byId(next,story.id);
        if (s == null) return false;
        String normalized = DocumentReading.normalize(title);
        for (Story other : next) if (!other.id.equals(s.id) && DocumentReading.normalize(other.title).equals(normalized)) return false;
        s.title = title.trim();
        return commit(next,current);
    }

    /** Exact ID selection from UI, or a uniquely matched title / whole word. */
    public synchronized Story byId(String id) { Story s = available() ? byId(list,id) : null; return s == null ? null : copy(s); }
    public synchronized List<Story> all() { return Collections.unmodifiableList(available() ? copyList() : new ArrayList<>()); }
    public synchronized boolean ambiguous(String query) { return candidates(query).size() > 1; }
    public synchronized Story find(String query) { List<Story> results = candidates(query); return results.size() == 1 ? copy(results.get(0)) : null; }

    private List<Story> candidates(String query) {
        List<Story> exact = new ArrayList<>(), best = new ArrayList<>();
        if (!available()) return best;
        String q = DocumentReading.normalize(query);
        if (q.isEmpty()) return best;
        for (Story s : list) if (DocumentReading.normalize(s.title).equals(q)) exact.add(s);
        if (!exact.isEmpty()) return exact;
        int bestScore = 0;
        for (Story s : list) {
            java.util.Set<String> words = new java.util.HashSet<>(java.util.Arrays.asList(
                    DocumentReading.normalize(s.title + " " + String.join(" ",s.characters)).split("\\s+")));
            int score = 0;
            for (String word : q.split("\\s+")) if (word.length() >= 3 && !word.equals("cuento") && words.contains(word)) score += word.length();
            if (score > bestScore) { best.clear(); bestScore = score; }
            if (score > 0 && score == bestScore) best.add(s);
        }
        return best;
    }

    public synchronized String describe() {
        if (!available()) return "No he podido abrir mi repertorio. Conservo el archivo para recuperar sus datos.";
        if (list.isEmpty()) return "Todavía no he leído ningún cuento. Dame uno en PDF desde «Documentos» y elige «Es un cuento».";
        StringBuilder b = new StringBuilder("Tengo ").append(list.size()).append(list.size() == 1 ? " cuento: " : " cuentos: ");
        for (int i = list.size()-1,n=0;i>=0 && n<12;i--,n++) {
            Story s=list.get(i); b.append(n==0?"":"; ").append('«').append(s.title).append('»');
            if (!s.characters.isEmpty()) {
                List<String> names=new ArrayList<>();
                for(String c:s.characters){names.add(c.split("[:,(—-]",2)[0].trim());if(names.size()==3)break;}
                b.append(" (").append(String.join(", ",names)).append(')');
            }
        }
        return b.append(". Pídeme «léeme el cuento de …» y te lo vuelvo a leer.").toString();
    }

    private boolean commit(List<Story> next, BooleanSupplier current) {
        if (!available || current == null || !current.getAsBoolean()) return false;
        String wanted = GSON.toJson(next);
        if (wanted.getBytes(StandardCharsets.UTF_8).length > 512000) return false;
        synchronized (StoryShelf.class) { try {
            if (!java.util.Objects.equals(committedRaw,store.read())) { available=false; return false; }
            if (!current.getAsBoolean()) return false;
            store.write(wanted);
            if (!wanted.equals(store.read())) { available=false; return false; }
            list = next; committedRaw=wanted;
            return current.getAsBoolean();
        } catch (Exception failed) {
            try { if (!java.util.Objects.equals(committedRaw,store.read())) available=false; }
            catch(Exception unavailable){available=false;}
            return false;
        } }
    }

    private static Story byId(List<Story> rows,String id) {
        if (id==null)return null;for(Story s:rows)if(id.equals(s.id))return s;return null;
    }
    private List<Story> copyList() { List<Story> out = new ArrayList<>(); for (Story s:list) out.add(copy(s)); return out; }
    private static Story copy(Story s) { return GSON.fromJson(GSON.toJson(s),Story.class); }
    private static boolean validTitle(String t) { return t!=null && !t.trim().isEmpty() && t.length()<=300
            && t.codePoints().noneMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT); }
    public static boolean validFile(String f) { return f!=null && f.length()<=180 && f.matches("[^/\\\\]+\\.txt") && !f.contains("..") && f.codePoints().noneMatch(c -> Character.isISOControl(c)
            || Character.getType(c) == Character.FORMAT); }
}
