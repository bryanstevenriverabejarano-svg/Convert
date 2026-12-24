package salve.sketch;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Punto de acceso Android: carga el repertorio una vez, prepara las transformadas fuera del hilo
 * principal y publica en el escenario el dibujo que Salve está trazando ahora.
 */
public final class Sketches {
    private static final String TAG = "SalveSketch";
    private static volatile SketchLibrary library;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "salve-sketch");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static final Map<String, SketchAnimation> ready = new LinkedHashMap<String, SketchAnimation>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, SketchAnimation> eldest) { return size() > 8; }
    };
    private static final java.util.Map<String,Long> pending=new java.util.HashMap<>();
    private static long cacheGeneration=-1,sequence;
    private static int queued;
    private static final java.util.LinkedHashSet<String> failed=new java.util.LinkedHashSet<>();
    private static volatile Context appContext;
    private static boolean owner(){Context app=appContext;if(app==null)return false;salve.core.identity.IdentityManager id=salve.core.identity.IdentityManager.get(app);return id.privateAccess()&&id.session().state()==salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR;}
    private static long ownerGeneration(){Context app=appContext;return app==null?-1:salve.core.identity.IdentityManager.get(app).session().generation();}

    private Sketches() { }

    private static volatile SketchLibrary builtIn;
    private static volatile LearnedSketches learnedStore;
    private static volatile int version;

    /**
     * Repertorio completo (de serie + aprendido). Bloquea la primera vez (≈0,3 MB de JSON);
     * llámese desde un hilo de fondo o tras {@link #preload}.
     */
    private static volatile long libraryGeneration=-1;
    public static SketchLibrary library(Context context) {
        if(context!=null)appContext=context.getApplicationContext();
        Context app=appContext;
        if(app==null)return null;
        synchronized(Sketches.class){
            if(builtIn==null)try(InputStream input=app.getAssets().open("sketch/library.json")){
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[16384];int n;
                while((n=input.read(buffer))!=-1){if(bytes.size()+n>2_000_000)throw new java.io.IOException("Biblioteca fuera de presupuesto");bytes.write(buffer,0,n);}
                builtIn=SketchLibrary.parse(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
            }catch(Exception|OutOfMemoryError error){Log.e(TAG,"No se pudo cargar el repertorio básico");return null;}
            if(!owner()){library=builtIn;libraryGeneration=-1;return builtIn;}
            long generation=ownerGeneration();
            if(library!=null&&libraryGeneration==generation)return library;
            SketchLibrary merged;
            try{merged=builtIn.withLearned(learned(app).all());}
            catch(RuntimeException|OutOfMemoryError failure){return builtIn;}
            if(!owner()||ownerGeneration()!=generation)return builtIn;
            library=merged;libraryGeneration=generation;return merged;
        }
    }

    private static volatile IconLibrary icons;

    /** Sus iconos de líneas (Tabler Icons, MIT) para tener referencias limpias sin internet; null si no cargan. */
    public static IconLibrary icons(Context context) {
        IconLibrary current = icons;
        if (current != null || context == null) return current;
        synchronized (Sketches.class) {
            if (icons != null) return icons;
            try (InputStream input = context.getApplicationContext().getAssets().open("sketch/icons.json")) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384]; int n;
                while ((n = input.read(buffer)) != -1) bytes.write(buffer, 0, n);
                icons = IconLibrary.parse(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            } catch (Exception | OutOfMemoryError error) {
                Log.w(TAG, "No se pudieron cargar los iconos de líneas", error);
            }
            return icons;
        }
    }

    /** Lo que ha aprendido a dibujar (files/sketch/learned.json). */
    public static LearnedSketches learned(Context context) {
        if(context!=null)appContext=context.getApplicationContext();
        LearnedSketches store = learnedStore;
        if (store != null) return store;
        synchronized (Sketches.class) {
            if (learnedStore == null)
                learnedStore = new LearnedSketches(new java.io.File(appContext.getFilesDir(), "sketch"),Sketches::owner);
            return learnedStore;
        }
    }

    private static volatile SketchJournal journal;

    /** Su diario de dibujo: cómo entiende cada cosa y cómo la dibujó (files/sketch/journal.json). */
    public static SketchJournal journal(Context context) {
        if(context!=null)appContext=context.getApplicationContext();
        SketchJournal j = journal;
        if (j != null) return j;
        synchronized (Sketches.class) {
            if (journal == null)
                journal = new SketchJournal(new java.io.File(appContext.getFilesDir(), "sketch"),Sketches::owner);
            return journal;
        }
    }

    /** Olvida un motivo aprendido (p. ej. una versión con la petición pegada al nombre). */
    public static void forget(Context context,String name){
        if(context!=null)appContext=context.getApplicationContext();
        long generation=ownerGeneration();
        java.util.function.BooleanSupplier valid=()->owner()&&ownerGeneration()==generation;
        if(!valid.getAsBoolean())throw new IllegalStateException("Sesión privada no vigente.");
        try{
            if(!learned(context).forget(name,valid))throw new IllegalStateException("No se confirmó el olvido del dibujo.");
            synchronized(Sketches.class){version++;libraryGeneration=-1;library=builtIn;}
            synchronized(ready){ready.clear();failed.clear();pending.clear();}
            if(valid.getAsBoolean())library(context);
        }catch(java.io.IOException failure){throw new IllegalStateException("No se confirmó el olvido del dibujo.",failure);}
    }

    /**
     * Aprende un motivo nuevo (cualquier hilo) y lo suma al repertorio en caliente.
     * @return la escena lista para dibujarlo
     */
    public static SketchScene learn(Context context, String name, List<float[]> strokes, float aspect, String source)
            throws java.io.IOException {
        return learn(context, name, strokes, aspect, source, null);
    }

    /** Con sus partes («cabeza», «brazos»…) para trazarlas y contarlas una a una. */
    public static SketchScene learn(Context context, String name, List<float[]> strokes, float aspect, String source,
                                    List<SketchLibrary.Part> parts) throws java.io.IOException {
        if(context!=null)appContext=context.getApplicationContext();
        long generation=ownerGeneration();
        java.util.function.BooleanSupplier valid=()->owner()&&ownerGeneration()==generation;
        if(!valid.getAsBoolean())throw new java.io.IOException("Sesión privada no vigente");
        SketchLibrary base=library(context);
        if(base==null||!valid.getAsBoolean())throw new java.io.IOException("Repertorio no disponible");
        SketchLibrary.Motif motif=learned(context).learn(name,strokes,aspect,source,parts,valid);
        synchronized(Sketches.class){version++;libraryGeneration=-1;library=builtIn;}
        if(!valid.getAsBoolean())throw new java.io.IOException("No mostrar el resultado de una sesión revocada.");
        library(context);
        main.post(()->{if(valid.getAsBoolean())for(Runnable l:new ArrayList<>(listeners))try{l.run();}catch(RuntimeException ignored){}});
        return SketchScene.compose(java.util.Collections.singletonList(motif));
    }

    /** Cambia cada vez que aprende algo: las vistas descartan escenas guardadas en caché. */
    public static int version() { return version; }

    /** Sólo devuelve la biblioteca si ya está cargada (seguro en el hilo principal). */
    public static SketchLibrary loaded(){return owner()&&libraryGeneration==ownerGeneration()?library:builtIn;}

    public static void preload(Context context) {
        Context app = context.getApplicationContext();
        worker.execute(() -> {
            if (library(app) != null) main.post(() -> { for (Runnable l : new ArrayList<>(listeners)) l.run(); });
        });
    }

    /** Animación lista para dibujar, o null mientras se calcula (se encola sola). */
    public static SketchAnimation animation(SketchScene scene) {
        if(scene==null||!owner())return null;
        final long generation=ownerGeneration();
        final long ticket;
        synchronized(ready){
            if(cacheGeneration!=generation){cacheGeneration=generation;ready.clear();failed.clear();pending.clear();}
            SketchAnimation done=ready.get(scene.cacheKey);
            if(done!=null||failed.contains(scene.cacheKey)||queued>=8||pending.containsKey(scene.cacheKey))return done;
            ticket=++sequence;pending.put(scene.cacheKey,ticket);queued++;
        }
        worker.execute(() -> {
            SketchAnimation made = null;
            try{boolean wanted;synchronized(ready){wanted=java.util.Objects.equals(pending.get(scene.cacheKey),ticket);}if(wanted&&owner()&&ownerGeneration()==generation)made=new SketchAnimation(scene);}
            catch(RuntimeException|OutOfMemoryError error){Log.w(TAG,"Escena local no dibujable");}
            synchronized (ready) {
                queued--;if(!java.util.Objects.equals(pending.get(scene.cacheKey),ticket))return;
                pending.remove(scene.cacheKey);
                if(owner()&&ownerGeneration()==generation){if(made!=null)ready.put(scene.cacheKey,made);else{failed.add(scene.cacheKey);while(failed.size()>32)failed.remove(failed.iterator().next());}}
            }
        });
        return null;
    }

    // ───────────── escenario ─────────────

    /** Lo que se ve en el escenario: escena y momento (uptime) en que empezó. */
    public static final class Showing {
        public final SketchScene scene;
        public final long startedAt;
        private final java.util.function.BooleanSupplier valid;
        private final long ownerGeneration;
        Showing(SketchScene scene,long startedAt,java.util.function.BooleanSupplier valid,long ownerGeneration){this.scene=scene;this.startedAt=startedAt;this.valid=valid;this.ownerGeneration=ownerGeneration;}
        boolean current(){try{return owner()&&Sketches.ownerGeneration()==ownerGeneration&&valid.getAsBoolean();}catch(RuntimeException invalid){return false;}}
    }

    private static volatile Showing showing;
    private static final java.util.concurrent.atomic.AtomicLong showingGeneration=new java.util.concurrent.atomic.AtomicLong();
    private static final List<Runnable> listeners = new ArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());

    /** Salve empieza a trazar esta escena en su espacio astral (cualquier hilo). */
    public static void show(SketchScene scene) { showGuarded(scene, () -> true); }

    /** Revalidate at the actual UI publication boundary, not just when posting. */
    public static void showGuarded(SketchScene scene,java.util.function.BooleanSupplier valid) {
        if(scene==null||valid==null||!owner()||!valid.getAsBoolean())return;
        final long ownerAt=ownerGeneration();
        final long generation=showingGeneration.get();
        animation(scene);
        main.post(()->{
            synchronized(Sketches.class){
                if(generation!=showingGeneration.get()||!owner()||ownerGeneration()!=ownerAt||!valid.getAsBoolean())return;
                Showing current=showing;
                if(current!=null&&current.current()&&current.scene.cacheKey.equals(scene.cacheKey)&&android.os.SystemClock.uptimeMillis()-current.startedAt<15000)return;
                if(current!=null)evict(current.scene);
                showing=new Showing(scene,android.os.SystemClock.uptimeMillis(),valid,ownerAt);
                salve.avatar.AstralBody.get().setDrawing("Dibujo local",12f);
            }
            for(Runnable l:new ArrayList<>(listeners))try{l.run();}catch(RuntimeException ignored){}
        });
    }

    public static Showing showing(){Showing s=showing;if(s!=null&&!s.current()){clearShowing(s);return null;}return s;}
    public static boolean animationFailed(SketchScene scene){synchronized(ready){return scene!=null&&failed.contains(scene.cacheKey);}}
    public static void evict(SketchScene scene){if(scene==null)return;synchronized(ready){ready.remove(scene.cacheKey);failed.remove(scene.cacheKey);pending.remove(scene.cacheKey);}}
    public static synchronized void clearShowing(){showingGeneration.incrementAndGet();Showing old=showing;showing=null;if(old!=null)evict(old.scene);main.post(()->{if(showing==null)salve.avatar.AstralBody.get().setDrawing(null);});}
    public static synchronized void clearShowing(Showing expected){if(showing==expected)clearShowing();}
    public static void addListener(Runnable l) { if (!listeners.contains(l)) listeners.add(l); }
    public static void removeListener(Runnable l) { listeners.remove(l); }
}
