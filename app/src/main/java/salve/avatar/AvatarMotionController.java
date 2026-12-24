package salve.avatar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Opt-in UI owner. Background workers cannot animate a session they never opened. */
public final class AvatarMotionController {
    public static final class Session {
        private final long id;
        private volatile boolean open = true;
        private final java.lang.ref.WeakReference<android.app.Activity> owner;
        private volatile long identityGeneration;
        private Session(long id,Object host) { this.id=id;android.app.Activity a=host instanceof android.app.Activity?(android.app.Activity)host:null; owner=new java.lang.ref.WeakReference<>(a);identityGeneration=a==null?-1:salve.core.identity.IdentityManager.get(a).session().generation(); }
    }
    private static final AvatarMotionController INSTANCE = new AvatarMotionController();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicLong ids = new AtomicLong();
    private final AvatarMotion motion = new AvatarMotion();
    private final List<Runnable> listeners = new ArrayList<>();
    private volatile Session current;
    private volatile AvatarMotion.Snapshot snapshot = motion.snapshot();
    private long lastFrame;
    private AvatarStore bodyStore;
    private AvatarWardrobeStore bodyWardrobe;
    private long appliedBodyCue;
    private AvatarMotionController() { }
    public static AvatarMotionController get() { return INSTANCE; }

    /** The owner is required but not retained, so this singleton never holds an Activity. */
    public synchronized Session openSession(Object owner) {
        if (owner == null) throw new IllegalArgumentException("A visual owner is required");
        if (owner instanceof Context) initializePreferences((Context) owner);
        if (current != null) current.open = false;
        Session session = new Session(ids.incrementAndGet(),owner);
        current = session;
        dispatch(session, m -> m.activate(session.id));
        return session;
    }
    public long beginTurn(Session session, String input) {
        long turn = ids.incrementAndGet();
        if(session==null)return turn;
        final long requested=ownerGeneration(session.owner.get());
        dispatch(session,m->{session.identityGeneration=ownerCurrent(session.owner.get(),requested)?requested:-1;m.beginTurn(session.id,turn,input);});return turn;
    }
    public void listening(Session s, boolean value) { dispatch(s, m -> m.listening(s.id, value)); }
    public void response(Session s, long turn, AvatarMotionProtocol.Result value) { dispatch(s, m -> m.response(s.id, turn, value)); }
    public void clarification(Session s, long turn) { dispatch(s, m -> m.clarification(s.id, turn)); }
    public void error(Session s, long turn) { dispatch(s, m -> m.error(s.id, turn)); }
    public void endTurn(Session s, long turn) { dispatch(s, m -> m.endTurn(s.id, turn)); }
    public void speechPending(Session s, long turn, String id) { dispatch(s, m -> m.speechPending(s.id, turn, id)); }
    public void speechStart(Session s, String id) { dispatch(s, m -> m.speechStart(s.id, id)); }
    public void speechRange(Session s, String id, int start, int end) { dispatch(s, m -> m.speechRange(s.id, id, start, end)); }
    public void speechEnd(Session s, String id) { dispatch(s, m -> m.speechEnd(s.id, id)); }
    public void pause(Session s) { dispatch(s, m -> m.pause(s.id)); }
    public void previewGesture(AvatarMotion.Gesture gesture, AvatarMotion.Expression expression) {
        // Existing overlay explicit tap: transient only, never a body or preference write.
        final Session before=current; onMain(()->{if(current!=before)return;advanceClock(SystemClock.uptimeMillis());motion.previewGesture(gesture,expression);publish();});
    }
    public void previewGesture(Context owner,AvatarMotion.Gesture gesture,AvatarMotion.Expression expression){
        final long g=ownerGeneration(owner);java.lang.ref.WeakReference<Context> host=new java.lang.ref.WeakReference<>(owner);
        onMain(()->{if(!ownerCurrent(host.get(),g))return;advanceClock(SystemClock.uptimeMillis());motion.previewGesture(gesture,expression);publish();});
    }
    public void previewBody(AvatarBodyCue body){ /* Legacy unbound invocation cannot persist a posture. */ }
    public void previewBody(Context owner,AvatarBodyCue body){
        final long g=ownerGeneration(owner);java.lang.ref.WeakReference<Context> host=new java.lang.ref.WeakReference<>(owner);
        onMain(()->{Context c=host.get();if(!ownerCurrent(c,g)||body==null||body==AvatarBodyCue.KEEP)return;
            AvatarWardrobeStore w=AvatarWardrobeStore.get(c);if(body.requiresCoreArtwork()&&!"core".equals(w.selected().template))return;
            if(!AvatarStore.get(c).change(body::apply))return;motion.previewBody(body);appliedBodyCue=motion.snapshot().bodyCueSerial;publish();});
    }
    /** Uses the application context only; room and conversation share the same persisted preference. */
    public void initializePreferences(Context context) {
        MotionPreferenceStore store = MotionPreferenceStore.get(context);
        AvatarStore poses = AvatarStore.get(context);
        AvatarWardrobeStore wardrobe = AvatarWardrobeStore.get(context);
        onMain(() -> { bodyStore = poses; bodyWardrobe = wardrobe; advanceClock(SystemClock.uptimeMillis()); motion.setPreferences(store.profile()); publish(); });
    }
    /** Feedback is an explicit UI action, not something inferred from a model's conversation. */
    public void recordFeedback(Context context,MotionPreferenceProfile.Feedback feedback){recordFeedback(context,feedback,null);}
    public void recordFeedback(Context context,MotionPreferenceProfile.Feedback feedback,Consumer<Boolean> result){
        if(feedback==null)throw new IllegalArgumentException("Missing movement feedback");
        final long g=ownerGeneration(context);java.lang.ref.WeakReference<Context> host=new java.lang.ref.WeakReference<>(context);
        onMain(()->{Context c=host.get();if(!ownerCurrent(c,g))return;boolean saved=false;
            try{advanceClock(SystemClock.uptimeMillis());motion.setPreferences(MotionPreferenceStore.get(c).record(feedback));publish();saved=true;}catch(RuntimeException refused){android.util.Log.w("Salve/Avatar","Preferencia no guardada");}
            if(result!=null&&ownerCurrent(c,g))result.accept(saved);
        });
    }
    private static long ownerGeneration(Context c){return c==null?-1:salve.core.identity.IdentityManager.get(c).session().generation();}
    private static boolean ownerCurrent(Context c,long g){
        if(!(c instanceof android.app.Activity)||g<0)return false;android.app.Activity a=(android.app.Activity)c;
        if(a.isFinishing()||a.isDestroyed()||!a.getWindow().getDecorView().isShown())return false;
        if(a instanceof androidx.lifecycle.LifecycleOwner && !((androidx.lifecycle.LifecycleOwner)a).getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))return false;
        if(!(a instanceof androidx.lifecycle.LifecycleOwner)&&!a.hasWindowFocus())return false;
        salve.core.identity.IdentityManager i=salve.core.identity.IdentityManager.get(c);return i.privateAccess()&&i.session().state()==salve.core.identity.SessionIdentity.State.VERIFIED_CREATOR&&i.session().generation()==g;
    }
    public synchronized void closeSession(Session s) {
        if (s == null || current != s) return;
        s.open = false; current = null;
        onMain(() -> { motion.close(s.id); publish(); });
    }
    public AvatarMotion.Snapshot snapshot() { return snapshot; }
    /** Renderers call on main with uptimeMillis; simultaneous views cannot advance time twice. */
    public AvatarMotion.Snapshot advance(long nowMillis) {
        requireMain();
        advanceClock(nowMillis);
        snapshot = motion.snapshot(); return snapshot;
    }
    private void advanceClock(long nowMillis) {
        if (nowMillis > lastFrame) {
            motion.advance(lastFrame == 0 ? 0f : (nowMillis - lastFrame) / 1000f);
            lastFrame = nowMillis;
        }
    }
    public void addListener(Runnable listener) {
        requireMain(); if (listener != null && !listeners.contains(listener)) listeners.add(listener);
    }
    public void removeListener(Runnable listener) { requireMain(); listeners.remove(listener); }
    private void dispatch(Session s, Consumer<AvatarMotion> event) {
        if (s == null || !s.open || current != s) return;
        onMain(() -> {
            if (s.open && current == s) {
                // Expire old cues before an event, so a newly delivered cue starts at its own time.
                advanceClock(SystemClock.uptimeMillis()); event.accept(motion); publish();
            }
        });
    }
    private void publish() {
        snapshot = motion.snapshot();
        // The motion state accepts session/turn ownership before exposing a new body cue.
        // Speech start/end never calls this path with a new cue, so talking cannot reset posture.
        if (bodyStore != null && appliedBodyCue != snapshot.bodyCueSerial) {
            appliedBodyCue = snapshot.bodyCueSerial;
            AvatarBodyCue cue = snapshot.bodyCue;
            Session session=current;
            if (cue != AvatarBodyCue.KEEP && session!=null && session.open && ownerCurrent(session.owner.get(),session.identityGeneration) && (!cue.requiresCoreArtwork()
                    || bodyWardrobe != null && "core".equals(bodyWardrobe.selected().template)))
                bodyStore.change(cue::apply);
        }
        for (Runnable listener : new ArrayList<>(listeners))try{listener.run();}catch(RuntimeException unavailable){android.util.Log.w("Salve/Avatar","Vista no disponible");}
    }
    private void onMain(Runnable action) {
        // Always enqueue: an inline microphone event must not overtake an earlier worker turn.
        main.post(action);
    }
    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Render on main thread");
    }
}
