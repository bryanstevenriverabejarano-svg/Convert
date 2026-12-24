package salve.data.salvente;

import android.content.Context;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import salve.core.salvente.SalventeCapability;
import salve.core.salvente.SalventeGenesisSession;
import salve.core.salvente.SalventeProfile;
import salve.core.salvente.SalventeProfileValidator;
import salve.core.salvente.SalventeTrait;

/**
 * Almacén de Salventes: fichas en salventes.db y recuerdos cifrados con la clave de cada uno.
 * La retirada se confirma sólo tras quitar la clave y los datos. Un fallo conserva el estado bloqueado.
 */
public final class SalventeRepository implements SalventeGenesisSession.Store {
    /** Recuerdos que conserva cada Salvente; los más antiguos se descartan. */
    public static final int MAX_MEMORIES = 500;
    public static final int MAX_MEMORY_CHARS = 2000;

    public static final class Memory {
        public final long at; public final String text;
        Memory(long at, String text) { this.at = at; this.text = text; }
    }

    private static final Object LOCAL_MUTATIONS = new Object();
    private static final java.util.concurrent.ConcurrentHashMap<String,Long> MEMORY_REVISIONS=new java.util.concurrent.ConcurrentHashMap<>();
    public long memoryRevision(String id){return MEMORY_REVISIONS.getOrDefault(id,0L);}
    private final SalventeDatabase db;
    private final SalventeIdentityManager identity;
    private final LongSupplier clock;

    public SalventeRepository(SalventeDatabase db, SalventeKeyVault keys, LongSupplier clock) {
        this.db = db; this.identity = new SalventeIdentityManager(db.dao(), keys); this.clock = clock;
    }

    public static SalventeRepository get(Context context) {
        return new SalventeRepository(SalventeDatabase.get(context), new AndroidSalventeKeyVault(), System::currentTimeMillis);
    }

    @Override public Collection<String> names() { return identity.takenNames(); }

    @Override public SalventeProfile create(SalventeProfile approved) {return create(approved,()->true);}
    @Override public SalventeProfile create(SalventeProfile approved,java.util.function.BooleanSupplier permitted) {
        synchronized (LOCAL_MUTATIONS) {
            if(!permitted.getAsBoolean())throw new IllegalStateException("Sesión privada no vigente.");
            try { identity.admit(approved); }
            catch (IllegalArgumentException | IllegalStateException invalid) { throw invalid; }
            catch (Exception keystore) { throw new IllegalStateException("No se pudo confirmar la creación de la clave local."); }
            try {
                db.runInTransaction(() -> {if(!permitted.getAsBoolean())throw new IllegalStateException("Sesión revocada.");db.dao().insert(toEntity(approved, clock.getAsLong()));if(!permitted.getAsBoolean())throw new IllegalStateException("Sesión revocada.");});
                return approved;
            } catch (RuntimeException failure) {
                try { identity.retire(approved.id); }
                catch (Exception cleanup) {
                    throw new IllegalStateException("No se guardó la ficha y no se pudo confirmar la retirada de su clave.");
                }
                throw new IllegalStateException("No se pudo guardar la ficha.");
            }
        }
    }

    public List<SalventeProfile> all() {
        List<SalventeProfile> out = new ArrayList<>();
        for (SalventeProfileEntity e : db.dao().all()) out.add(fromEntity(e));
        return out;
    }

    public SalventeProfile get(String id) { SalventeProfileEntity e = db.dao().get(id); return e == null ? null : fromEntity(e); }

    public boolean setState(String id, SalventeProfile.State state) {return setState(id,state,()->true);}
    public boolean setState(String id, SalventeProfile.State state,java.util.function.BooleanSupplier permitted) {return setStateIfExpected(id,null,state,permitted);}
    public boolean setStateIfExpected(String id,SalventeProfile.State expected,SalventeProfile.State state,java.util.function.BooleanSupplier permitted) {
        synchronized (LOCAL_MUTATIONS) {
            if(expected!=null&&!expected.name().equals(db.dao().state(id)))return false;
            if(!permitted.getAsBoolean())return false;
            if (state == null) return false;
            if (state == SalventeProfile.State.ACTIVO) {
                try { if (!identity.keys().exists(id)) return false; }
                catch (Exception unavailable) { return false; }
            }
            if(!permitted.getAsBoolean())return false;
            return db.dao().setState(id, state.name(), clock.getAsLong()) == 1;
        }
    }

    public boolean retiring(String id) { return "RETIRANDO".equals(db.dao().state(id)); }

    /** Revoke before erasing: failure leaves the record blocked and permits an explicit retry. */
    public boolean delete(String id) {return delete(id,()->true);}
    public boolean delete(String id,java.util.function.BooleanSupplier permitted) {
        synchronized (LOCAL_MUTATIONS) {
            if(!permitted.getAsBoolean())return false;
            if (db.dao().beginRetire(id, clock.getAsLong()) != 1) return false;
            try { identity.retire(id); }
            catch (Exception unconfirmed) { return false; }
            try {
                db.runInTransaction(() -> {
                    db.dao().deleteMemories(id);
                    if (db.dao().finishRetire(id, clock.getAsLong()) != 1)
                        throw new IllegalStateException("Retirada de datos no confirmada");
                });
                return true;
            } catch (RuntimeException unconfirmed) { return false; }
        }
    }

    /** Guarda un recuerdo en el espacio del Salvente, cifrado con su clave. */
    public void remember(String id,String text){rememberIfCurrent(id,text,()->true);}
    public void rememberIfCurrent(String id,String text,java.util.function.BooleanSupplier current){
        if(!current.getAsBoolean())throw new IllegalStateException("Turno cancelado.");
        if (text == null || text.trim().isEmpty()) return;
        if (db.dao().countId(id) == 0) throw new IllegalArgumentException("Ese Salvente no existe");
        String value = text.trim().length() > MAX_MEMORY_CHARS ? text.trim().substring(0, MAX_MEMORY_CHARS) : text.trim();
        SalventeKeyVault.Sealed sealed;
        try { sealed = identity.keys().seal(id, value.getBytes(StandardCharsets.UTF_8)); }
        catch (Exception keystore) { throw new IllegalStateException("No se pudo cifrar el recuerdo"); }
        SalventeMemoryEntity m = new SalventeMemoryEntity();
        m.salventeId = id; m.createdAt = clock.getAsLong(); m.iv = sealed.iv; m.ciphertext = sealed.ciphertext;
        synchronized(LOCAL_MUTATIONS){db.runInTransaction(()->{
            SalventeProfileEntity now=db.dao().get(id);
            if(now==null||!SalventeProfile.State.ACTIVO.name().equals(now.state)||!current.getAsBoolean())throw new IllegalStateException("Turno cancelado o perfil en pausa.");
            db.dao().insertMemory(m);db.dao().trimMemories(id,MAX_MEMORIES);
            if(!current.getAsBoolean())throw new IllegalStateException("Turno cancelado.");
        });}
    }

    /** Never present a partially unreadable set as an empty or successful read. */
    public List<Memory> memories(String id, int limit) {
        if (limit <= 0) return java.util.Collections.emptyList(); // No reads or decryption without a positive quota.
        synchronized (LOCAL_MUTATIONS) {
            String state = db.dao().state(id);
            if ("RETIRANDO".equals(state) || "RETIRADO".equals(state))
                throw new IllegalStateException("Perfil retirado o retirada pendiente.");
            List<Memory> out = new ArrayList<>();
            for (SalventeMemoryEntity m : db.dao().memories(id, Math.min(limit, MAX_MEMORIES))) {
                byte[] plain = null;
                try {
                    plain = identity.keys().open(id, m.iv, m.ciphertext);
                    out.add(new Memory(m.createdAt, new String(plain, StandardCharsets.UTF_8)));
                } catch (Exception unreadable) {
                    throw new IllegalStateException("No se pudo comprobar la lectura de todos los recuerdos.");
                } finally {
                    if (plain != null) java.util.Arrays.fill(plain, (byte) 0);
                }
            }
            return out;
        }
    }

    public int memoryCount(String id) { return db.dao().memoryCount(id); }

    /** Olvida todo lo que recuerda un Salvente; conserva su identidad y su clave. */
    public int forgetMemories(String id) {return forgetMemories(id,()->true);}
    public int forgetMemories(String id,java.util.function.BooleanSupplier permitted) {
        synchronized(LOCAL_MUTATIONS){
            if(!permitted.getAsBoolean())throw new IllegalStateException("Sesión privada no vigente.");
            final int[] deleted={0};
            db.runInTransaction(()->{
                if(!permitted.getAsBoolean()||db.dao().countId(id)==0)throw new IllegalStateException("Perfil no disponible.");
                deleted[0]=db.dao().deleteMemories(id);
                if(db.dao().memoryCount(id)!=0||!permitted.getAsBoolean())throw new IllegalStateException("Olvido no confirmado.");
            });
            MEMORY_REVISIONS.merge(id,1L,Long::sum);
            return deleted[0];
        }
    }

    /** Para la conversación: sus recuerdos más recientes, ya descifrados. */
    public java.util.List<salve.core.salvente.SalventeMind.Memory> recentForMind(String id, int max) {
        java.util.List<salve.core.salvente.SalventeMind.Memory> out = new ArrayList<>();
        for (Memory m : memories(id, max)) out.add(new salve.core.salvente.SalventeMind.Memory(m.at, m.text));
        return out;
    }

    /** Whole-profile export is disabled; it would expose agent state and capabilities. */
    public List<salve.core.salvente.SalventeArchive.Entry> exportAll() {
        throw new IllegalStateException(SalventeGuardianBackup.UNAVAILABLE);
    }

    /** Previously deleted or archived profiles cannot be reactivated from old copies. */
    public boolean restore(salve.core.salvente.SalventeArchive.Entry entry) {
        return false;
    }

    static SalventeProfileEntity toEntity(SalventeProfile p, long now) {
        SalventeProfileEntity e = new SalventeProfileEntity();
        e.id = p.id; e.name = p.name; e.nameKey = SalventeProfileValidator.nameKey(p.name); e.species = p.species;
        e.purpose = p.purpose; e.greeting = p.greeting; e.state = p.state.name(); e.origin = p.origin.name();
        Map<String, Double> traits = new LinkedHashMap<>();
        for (SalventeTrait t : SalventeTrait.values()) traits.put(t.key, p.trait(t));
        e.traits = traits;
        List<String> caps = new ArrayList<>();
        for (SalventeCapability c : p.capabilities) caps.add(c.name());
        e.capabilities = caps;
        e.createdAt = p.createdAt; e.updatedAt = now;
        return e;
    }

    static SalventeProfile fromEntity(SalventeProfileEntity e) {
        EnumMap<SalventeTrait, Double> traits = new EnumMap<>(SalventeTrait.class);
        for (Map.Entry<String, Double> t : e.traits.entrySet()) {
            SalventeTrait trait = SalventeTrait.fromKey(t.getKey());
            if (trait == null || t.getValue() == null) throw new IllegalStateException("Rasgos de ficha no válidos.");
            traits.put(trait, t.getValue());
        }
        EnumSet<SalventeCapability> caps = EnumSet.noneOf(SalventeCapability.class);
        for (String c : e.capabilities) {
            SalventeCapability cap = SalventeCapability.fromKey(c);
            if (cap == null || !caps.add(cap)) throw new IllegalStateException("Capacidades de ficha no válidas.");
        }
        SalventeProfile.State state;
        if ("RETIRANDO".equals(e.state)) state = SalventeProfile.State.PAUSADO;
        else try { state = SalventeProfile.State.valueOf(e.state); }
        catch (RuntimeException unknown) { throw new IllegalStateException("Estado de ficha no válido."); }
        SalventeProfile.Origin origin;
        try { origin = SalventeProfile.Origin.valueOf(e.origin); }
        catch (RuntimeException unknown) { throw new IllegalStateException("Origen de ficha no válido."); }
        SalventeProfile profile = new SalventeProfile(e.id, e.name, e.species, e.purpose, e.greeting, traits, caps, state, origin, e.createdAt);
        if (!SalventeProfileValidator.validate(profile, java.util.Collections.emptyList()).ok()
                || !SalventeProfileValidator.nameKey(profile.name).equals(e.nameKey))
            throw new IllegalStateException("Ficha no válida; acceso bloqueado.");
        return profile;
    }
}
