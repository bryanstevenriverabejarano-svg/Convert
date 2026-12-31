package salve.core.evaluation;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.BooleanSupplier;

/**
 * Isolated derived-index experiment. No production callers, no Room reads or writes,
 * no cloud or owner data. The caller must supply independently verified source metadata.
 */
public final class IncrementalMemoryShadow implements AutoCloseable {
    private static final int PAGE=128, BATCH=256, MAX_DIM=4096, MAX_K=16;
    private static final String TABLE="shadow_vector";
    private final SQLiteDatabase db;
    private final String model;
    private final int dim;
    private final String instance=java.util.UUID.randomUUID().toString();

    public enum Status { COMPLETE, INCOMPLETE, CANCELLED, CORRUPT }
    public static final class Source {
        public final long id, revision;
        public final String fingerprint;
        public Source(long id,long revision,String fingerprint) {
            if(id<=0||revision<0||fingerprint==null||!fingerprint.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Invalid synthetic source identity");
            this.id=id;this.revision=revision;this.fingerprint=fingerprint;
        }
    }
    public static final class Token {
        public final Source source;
        public final long stamp;
        private final String instance;
        private Token(Source source,long stamp,String instance){this.source=source;this.stamp=stamp;this.instance=instance;}
    }
    public static final class Encoded {
        public final Token token;
        private final float[] values;
        public Encoded(Token token,float[] values){
            if(token==null||values==null)throw new IllegalArgumentException("Missing embedding");
            this.token=token;this.values=values.clone();
        }
    }
    public static final class Hit {
        public final long id;
        public final double score;
        private final long rankOrder;
        private Hit(long id,double score,long rankOrder){this.id=id;this.score=score;this.rankOrder=rankOrder;}
    }
    public static final class Result {
        public final Status status;
        public final long generation, examined;
        public final int maxPage;
        public final List<Hit> hits;
        private Result(Status status,long generation,long examined,int maxPage,List<Hit> hits){
            this.status=status;this.generation=generation;this.examined=examined;this.maxPage=maxPage;
            this.hits=Collections.unmodifiableList(new ArrayList<>(hits));
        }
    }
    /**
     * The lab accepts an explicit file named shadow-*.db, never a production database.
     * A model/dimension mismatch fails closed; no automatic deletion or migration.
     */
    public IncrementalMemoryShadow(File file,String model,int dimension) {
        if(file==null||!file.getName().matches("shadow-[a-zA-Z0-9_-]+\\.db")
                ||model==null||!model.matches("[a-zA-Z0-9._-]{1,120}")||dimension<1||dimension>MAX_DIM)
            throw new IllegalArgumentException("Invalid experiment namespace");
        this.model=model;this.dim=dimension;
        db=SQLiteDatabase.openOrCreateDatabase(file,null);
        try {
            db.execSQL("PRAGMA cache_size=-4096");
            db.beginTransactionNonExclusive();
            try {
                db.execSQL("CREATE TABLE IF NOT EXISTS shadow_meta (singleton INTEGER PRIMARY KEY CHECK(singleton=1), model TEXT NOT NULL, dim INTEGER NOT NULL, generation INTEGER NOT NULL)");
                db.execSQL("CREATE TABLE IF NOT EXISTS "+TABLE+" (id INTEGER PRIMARY KEY, rev INTEGER NOT NULL, fp TEXT NOT NULL, stamp INTEGER NOT NULL, pending INTEGER NOT NULL CHECK(pending IN (0,1)), scale REAL, vec BLOB, checksum TEXT, rank_order INTEGER)");
                db.execSQL("CREATE TABLE IF NOT EXISTS shadow_deleted (id INTEGER PRIMARY KEY, rev INTEGER NOT NULL)");
                boolean rankColumn=false;try(Cursor c=db.rawQuery("PRAGMA table_info("+TABLE+")",null)){while(c.moveToNext())if("rank_order".equals(c.getString(1)))rankColumn=true;}
                if(!rankColumn)throw new IllegalStateException("Legacy experiment has no durable ranking order; create a fresh synthetic index");
                db.execSQL("CREATE INDEX IF NOT EXISTS shadow_pending ON "+TABLE+"(pending,id)");
                db.execSQL("INSERT OR IGNORE INTO shadow_meta VALUES(1,?,?,0)",new Object[]{model,dim});
                try(Cursor c=db.rawQuery("SELECT model,dim FROM shadow_meta WHERE singleton=1",null)){
                    if(!c.moveToFirst()||!model.equals(c.getString(0))||dim!=c.getInt(1))
                        throw new IllegalStateException("Different embedding space; use another experimental index");
                }
                db.setTransactionSuccessful();
            } finally {db.endTransaction();}
        } catch(RuntimeException e){db.close();throw e;}
    }
    private long gen(){return DatabaseUtils.longForQuery(db,"SELECT generation FROM shadow_meta WHERE singleton=1",null);}
    private long bump(){
        db.execSQL("UPDATE shadow_meta SET generation=generation+1 WHERE singleton=1");
        return gen();
    }
    private static String key(long id){return Long.toString(id);}
    private static void batch(int n){if(n<1||n>BATCH)throw new IllegalArgumentException("Bad batch");}
    /** Observe only changed/new source metadata in a transaction. No embeddings are regenerated here. */
    public synchronized int observe(List<Source> sources){
        if(sources==null)throw new IllegalArgumentException("Missing sources");batch(sources.size());
        for(Source s:sources)if(s==null)throw new IllegalArgumentException("Missing source");
        db.beginTransactionNonExclusive();
        try{
            int changed=0;
            for(Source s:sources){
                if(s.revision<=revisionOf("shadow_deleted",s.id))continue;
                try(Cursor c=db.rawQuery("SELECT rev,fp FROM "+TABLE+" WHERE id=?",new String[]{key(s.id)})){
                    if(c.moveToFirst()){
                        long previous=c.getLong(0);
                        if(s.revision<previous)continue;
                        if(s.revision==previous){
                            if(s.fingerprint.equals(c.getString(1)))continue;
                            throw new IllegalStateException("Conflicting fingerprint for same source revision");
                        }
                    }
                }
                ContentValues v=new ContentValues();
                v.put("id",s.id);v.put("rev",s.revision);v.put("fp",s.fingerprint);v.put("stamp",bump());
                v.put("pending",1);v.putNull("scale");v.putNull("vec");v.putNull("checksum");v.putNull("rank_order");
                if(db.insertWithOnConflict(TABLE,null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new IllegalStateException("Observe failed");
                changed++;
            }
            db.setTransactionSuccessful();return changed;
        }finally{db.endTransaction();}
    }
    private long revisionOf(String table,long id){
        try(Cursor c=db.rawQuery("SELECT rev FROM "+table+" WHERE id=?",new String[]{key(id)})){
            return c.moveToFirst()?c.getLong(0):-1;
        }
    }
    /** Convenience for synthetic callers; real feed must supply the durable deletion sequence. */
    public synchronized boolean delete(long id){long rev=revisionOf(TABLE,id);return rev<0?false:delete(id,rev);}
    /** A durable tombstone prevents delayed observation or embedding receipts from resurrecting an old source. */
    public synchronized boolean delete(long id,long revision){
        if(id<=0||revision<0)throw new IllegalArgumentException("Invalid deletion revision");
        db.beginTransactionNonExclusive();
        try{
            long current=revisionOf(TABLE,id),tombstone=revisionOf("shadow_deleted",id);
            if(revision<current||revision<=tombstone){db.setTransactionSuccessful();return false;}
            ContentValues v=new ContentValues();v.put("id",id);v.put("rev",revision);
            if(db.insertWithOnConflict("shadow_deleted",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new IllegalStateException("Tombstone failed");
            db.delete(TABLE,"id=?",new String[]{key(id)});bump();db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    /** Synthetic bridge only: the checkpoint and vector metadata share this same SQLite transaction. */
    public synchronized boolean bindSourceEpoch(String epoch){
        if(epoch==null||epoch.isEmpty()||epoch.length()>80)return false;
        db.beginTransactionNonExclusive();try{
            db.execSQL("CREATE TABLE IF NOT EXISTS shadow_source_checkpoint(singleton INTEGER PRIMARY KEY CHECK(singleton=1),epoch TEXT NOT NULL,seq INTEGER NOT NULL)");
            try(Cursor c=db.rawQuery("SELECT epoch FROM shadow_source_checkpoint WHERE singleton=1",null)){if(c.moveToFirst()){boolean same=epoch.equals(c.getString(0));db.setTransactionSuccessful();return same;}}
            if(count()!=0)return false;db.execSQL("INSERT INTO shadow_source_checkpoint VALUES(1,?,0)",new Object[]{epoch});db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    synchronized ShadowSourceProtocol.Watermark sourceCheckpoint(){
        try(Cursor c=db.rawQuery("SELECT epoch,seq FROM shadow_source_checkpoint WHERE singleton=1",null)){
            return c.moveToFirst()?new ShadowSourceProtocol.Watermark(c.getString(0),c.getLong(1),true):null;
        }catch(RuntimeException unbound){return null;}
    }
    synchronized boolean applySourceBatch(SyntheticSourceFeed.Page page,BooleanSupplier cancelled){
        if(page==null||cancelled==null||cancelled.getAsBoolean())return false;
        db.beginTransactionNonExclusive();try{
            ShadowSourceProtocol.Watermark before=sourceCheckpoint();
            ShadowSourceProtocol.Plan plan=ShadowSourceProtocol.plan(before,page.watermark,page.receipts,cancelled.getAsBoolean());
            if(plan.status!=ShadowSourceProtocol.Status.READY&&plan.status!=ShadowSourceProtocol.Status.MORE)return false;
            for(ShadowSourceProtocol.Change change:plan.operations){
                if(cancelled.getAsBoolean())return false;
                if(change.kind==ShadowSourceProtocol.Kind.UPSERT){
                    if(observe(Collections.singletonList(new Source(change.id,change.seq,change.fingerprint)))!=1)throw new IllegalStateException("Unexpected replay or revision divergence");
                }else if(change.kind==ShadowSourceProtocol.Kind.DELETE){
                    if(!delete(change.id,change.seq))throw new IllegalStateException("Unexpected deletion divergence");
                }
            }
            if(cancelled.getAsBoolean())return false;
            ContentValues v=new ContentValues();v.put("seq",plan.target.sequence);
            if(db.update("shadow_source_checkpoint",v,"singleton=1 AND epoch=? AND seq=?",new String[]{before.epoch,Long.toString(before.sequence)})!=1)throw new IllegalStateException("Checkpoint changed");
            db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    synchronized boolean readyForSource(SyntheticSourceFeed source,boolean authorized){
        if(source==null)return false;
        return ShadowSourceProtocol.canReadCandidates(sourceCheckpoint(),source.watermark(),pendingCount()!=0,true,authorized);
    }
    /** Re-read exact source metadata against the captured watermark. A newer source means fallback, not deletion. */
    synchronized boolean exactCandidateStillCurrent(long id,SyntheticSourceFeed source,ShadowSourceProtocol.Watermark captured,boolean authorized){
        if(source==null||!authorized||!readyForSource(source,true))return false;
        try(Cursor c=db.rawQuery("SELECT rev,fp FROM "+TABLE+" WHERE id=? AND pending=0",new String[]{key(id)})){
            if(!c.moveToFirst())return false;
            ShadowSourceProtocol.Change selected=new ShadowSourceProtocol.Change(c.getLong(0),id,ShadowSourceProtocol.Kind.UPSERT,c.getString(1));
            return ShadowSourceProtocol.matchesCurrent(selected,source.current(id),captured,source.watermark(),authorized);
        }
    }
    public synchronized long count(){return DatabaseUtils.longForQuery(db,"SELECT COUNT(*) FROM "+TABLE,null);}
    public synchronized long pendingCount(){return DatabaseUtils.longForQuery(db,"SELECT COUNT(*) FROM "+TABLE+" WHERE pending=1",null);}
    /** Indexed dirty queue; idle polls never read the vector payloads or unchanged rows. */
    public synchronized List<Token> pending(int limit){
        if(limit<1||limit>BATCH)throw new IllegalArgumentException("Bad pending limit");
        List<Token> out=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT id,rev,fp,stamp FROM "+TABLE+" WHERE pending=1 ORDER BY id LIMIT ?",new String[]{Integer.toString(limit)})){
            while(c.moveToNext())out.add(new Token(new Source(c.getLong(0),c.getLong(1),c.getString(2)),c.getLong(3),instance));
        }
        return out;
    }
    /** Commits only still-pending exact source stamps; duplicate, changed and deleted receipts rejected. */
    public synchronized int commit(List<Encoded> encoded){
        if(encoded==null)throw new IllegalArgumentException("Missing encoded batch");batch(encoded.size());
        List<Quantized> prepared=new ArrayList<>();
        for(Encoded e:encoded){if(e==null)throw new IllegalArgumentException("Null embedding");prepared.add(quantize(e.values,dim));}
        db.beginTransactionNonExclusive();
        try{
            int accepted=0;
            for(int i=0;i<encoded.size();i++){
                Token t=encoded.get(i).token;Quantized q=prepared.get(i);
                if(!instance.equals(t.instance))continue;
                ContentValues v=new ContentValues();
                v.put("pending",0);v.put("scale",q.scale);v.put("vec",q.bytes);
                long rankOrder=gen()+1;v.put("rank_order",rankOrder);
                v.put("checksum",checksum(t,q,rankOrder));
                int n=db.update(TABLE,v,"id=? AND rev=? AND fp=? AND stamp=? AND pending=1",
                        new String[]{key(t.source.id),key(t.source.revision),t.source.fingerprint,key(t.stamp)});
                if(n==1){accepted++;bump();}
            }
            db.setTransactionSuccessful();return accepted;
        }finally{db.endTransaction();}
    }
    public synchronized boolean isCurrent(long generation){return gen()==generation;}
    /**
     * Bounded snapshot search; no ranking returned while pending, corrupted, or cancelled.
     * Read transaction serializes concurrent writers until completion in this lab.
     * Caller must revalidate generation and source provenance before any eventual real use.
     */
    public synchronized Result nearest(float[] query,int k,BooleanSupplier cancelled){
        if(k<1||k>MAX_K||cancelled==null)throw new IllegalArgumentException("Bad search");
        float[] q=normalize(query,dim);
        db.beginTransactionNonExclusive();
        try{
            long generation=gen(),examined=0,after=0;int maxPage=0;
            if(cancelled.getAsBoolean())return empty(Status.CANCELLED,generation,examined,maxPage);
            if(pendingCount()!=0)return empty(Status.INCOMPLETE,generation,examined,maxPage);
            Comparator<Hit> ranking=Comparator.comparingDouble((Hit h)->h.score).reversed().thenComparingLong(h->h.rankOrder).thenComparingLong(h->h.id);
            PriorityQueue<Hit> top=new PriorityQueue<>(k,ranking.reversed());
            while(true){
                if(cancelled.getAsBoolean())return empty(Status.CANCELLED,generation,examined,maxPage);
                int page=0;
                try(Cursor c=db.rawQuery("SELECT id,rev,fp,stamp,scale,vec,checksum,rank_order FROM "+TABLE+" WHERE id>? ORDER BY id LIMIT "+PAGE,
                        new String[]{key(after)})){
                    while(c.moveToNext()){
                        if(cancelled.getAsBoolean())return empty(Status.CANCELLED,generation,examined,maxPage);
                        long id=c.getLong(0);after=id;page++;examined++;maxPage=Math.max(maxPage,page);
                        float scale=c.getFloat(4);byte[] bytes=c.getBlob(5);
                        if(bytes==null||bytes.length!=dim||!Float.isFinite(scale)||scale<=0||c.isNull(6)||c.isNull(7)||c.getLong(7)<=0||c.getLong(7)>generation)
                            return empty(Status.CORRUPT,generation,examined,maxPage);
                        Token t;
                        try{t=new Token(new Source(id,c.getLong(1),c.getString(2)),c.getLong(3),instance);}
                        catch(IllegalArgumentException corrupt){return empty(Status.CORRUPT,generation,examined,maxPage);}
                        Quantized entry=new Quantized(scale,bytes);
                        long rankOrder=c.getLong(7);
                        if(!checksum(t,entry,rankOrder).equals(c.getString(6)))return empty(Status.CORRUPT,generation,examined,maxPage);
                        Hit h=new Hit(id,score(q,entry),rankOrder);
                        if(top.size()<k)top.add(h);
                        else if(ranking.compare(h,top.peek())<0){top.poll();top.add(h);}
                    }
                }
                if(page<PAGE)break;
            }
            if(cancelled.getAsBoolean())return empty(Status.CANCELLED,generation,examined,maxPage);
            List<Hit> hits=new ArrayList<>(top);hits.sort(ranking);
            db.setTransactionSuccessful();return new Result(Status.COMPLETE,generation,examined,maxPage,hits);
        }finally{db.endTransaction();}
    }
    private static Result empty(Status s,long generation,long examined,int page){return new Result(s,generation,examined,page,Collections.emptyList());}
    static final class Quantized {
        final float scale;final byte[] bytes;
        Quantized(float scale,byte[] bytes){this.scale=scale;this.bytes=bytes;}
    }
    static float[] normalize(float[] input,int dim){
        if(input==null||input.length!=dim)throw new IllegalArgumentException("Wrong dimension");
        double sum=0;
        for(float x:input){if(!Float.isFinite(x))throw new IllegalArgumentException("Nonfinite vector");sum+=(double)x*x;}
        double norm=Math.sqrt(sum);float[] out=new float[dim];
        if(norm>0)for(int i=0;i<dim;i++)out[i]=(float)(input[i]/norm);
        return out;
    }
    static Quantized quantize(float[] v,int dim){
        float[] n=normalize(v,dim);float max=0;for(float x:n)max=Math.max(max,Math.abs(x));
        float scale=max==0?1f:max/127f;
        byte[] bytes=new byte[dim];for(int i=0;i<dim;i++)bytes[i]=(byte)Math.round(n[i]/scale);
        return new Quantized(scale,bytes);
    }
    static double score(float[] normalized,Quantized entry){
        double dot=0,norm=0;
        for(int i=0;i<normalized.length;i++){double v=entry.bytes[i]*entry.scale;dot+=normalized[i]*v;norm+=v*v;}
        return norm==0?0:dot/Math.sqrt(norm);
    }
    private String checksum(Token t,Quantized q,long rankOrder){
        try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            d.update(model.getBytes(StandardCharsets.UTF_8));d.update((byte)0);
            d.update(ByteBuffer.allocate(40).putLong(t.source.id).putLong(t.source.revision).putLong(t.stamp).putLong(rankOrder).putInt(dim).putInt(Float.floatToIntBits(q.scale)).array());
            d.update(t.source.fingerprint.getBytes(StandardCharsets.US_ASCII));d.update(q.bytes);
            byte[] digest=d.digest();char[] hex=new char[digest.length*2];
            String chars="0123456789abcdef";
            for(int i=0;i<digest.length;i++){int b=digest[i]&255;hex[i*2]=chars.charAt(b>>>4);hex[i*2+1]=chars.charAt(b&15);}
            return new String(hex);
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    @Override public synchronized void close(){db.close();}
}
