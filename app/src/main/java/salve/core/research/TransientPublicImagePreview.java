package salve.core.research;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Bounded, display-only references to previously retrieved public images; no disk or memory archive. */
public final class TransientPublicImagePreview {
    public static final long TTL_MS = 10*60*1000L;
    private static final int CAPACITY = 3;
    private static final Cache GLOBAL = new Cache(() -> System.nanoTime()/1_000_000L);
    private TransientPublicImagePreview() {}
    public static String remember(RecentPublicVisualReference.Item item) { return GLOBAL.remember(item); }
    public static RecentPublicVisualReference.Item resolve(String key) { return GLOBAL.resolve(key); }
    public static long remainingMillis(String key) { return GLOBAL.remainingMillis(key); }
    public static void expire(String key) { GLOBAL.expire(key); }
    public static void clearAll() { GLOBAL.clear(); }
    public static boolean validKey(String key) { return key != null && key.matches("[a-f0-9]{32}"); }

    public static final class Cache {
        private final LongSupplier clock;
        private final Map<String,Entry> entries=new LinkedHashMap<>();
        private static final class Entry {
            final RecentPublicVisualReference.Item item; final long at;
            Entry(RecentPublicVisualReference.Item item,long at){this.item=item;this.at=at;}
        }
        public Cache(LongSupplier clock) { this.clock=clock; }
        public synchronized String remember(RecentPublicVisualReference.Item item) {
            if(item==null)return null;
            prune();
            while(entries.size()>=CAPACITY) entries.remove(entries.keySet().iterator().next());
            String key=UUID.randomUUID().toString().replace("-","");
            entries.put(key,new Entry(item,clock.getAsLong()));
            return key;
        }
        public synchronized RecentPublicVisualReference.Item resolve(String key) {
            if(!validKey(key))return null;
            prune();
            Entry e=entries.get(key);
            return e==null?null:e.item;
        }
        public synchronized long remainingMillis(String key){
            if(!validKey(key))return 0;
            prune();
            Entry e=entries.get(key);
            if(e==null)return 0;
            return Math.max(1,TTL_MS+1-(clock.getAsLong()-e.at));
        }
        public synchronized void expire(String key){entries.remove(key);}
        public synchronized void clear(){entries.clear();}
        private void prune(){
            long now=clock.getAsLong();
            entries.entrySet().removeIf(x->now-x.getValue().at<0||now-x.getValue().at>TTL_MS);
        }
    }
}
