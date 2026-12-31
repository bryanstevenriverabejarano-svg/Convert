package salve.core.evaluation;

import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import static salve.core.evaluation.ShadowSourceProtocol.*;

/** Synthetic-only source database mirroring the seven Room column types, never opens Salve's actual database. */
public final class SyntheticSourceFeed implements AutoCloseable {
    private final SQLiteDatabase db;
    static final int PAGE=128;
    static String seqQuery="SELECT coalesce((SELECT seq FROM sqlite_sequence WHERE name='feed'),0)";
    public SyntheticSourceFeed(File file){
        if(file==null||!file.getName().matches("shadow-source-[a-zA-Z0-9_-]+\\.db"))throw new IllegalArgumentException("Synthetic source namespace only");
        db=SQLiteDatabase.openOrCreateDatabase(file,null);db.execSQL("CREATE TABLE IF NOT EXISTS recuerdos(id INTEGER PRIMARY KEY AUTOINCREMENT,frase TEXT,emocion TEXT,intensidad INTEGER,etiquetas TEXT,binario TEXT,timestamp INTEGER)");
    }
    void insert(long id,String text,long time){db.execSQL("INSERT INTO recuerdos(id,frase,intensidad,timestamp) VALUES(?,?,0,?)",new Object[]{id,text,time});}
    void edit(long id,String text){db.execSQL("UPDATE recuerdos SET frase=? WHERE id=?",new Object[]{text,id});}
    void delete(long id){db.execSQL("DELETE FROM recuerdos WHERE id=?",new Object[]{id});}
    void restoring(boolean restored){db.execSQL("UPDATE src_meta SET ready=? WHERE singleton=1",new Object[]{restored?1:0});}
    /** One transaction seeds all pre-existing IDs and installs future atomic change receipts. */
    String install(){
        db.beginTransactionNonExclusive();try{
            db.execSQL("CREATE TABLE IF NOT EXISTS src_meta(singleton INTEGER PRIMARY KEY CHECK(singleton=1),epoch TEXT NOT NULL,ready INTEGER NOT NULL)");
            String epoch;
            try(Cursor c=db.rawQuery("SELECT epoch FROM src_meta WHERE singleton=1",null)){if(c.moveToFirst()){epoch=c.getString(0);db.setTransactionSuccessful();return epoch;}}
            epoch=UUID.randomUUID().toString();
            db.execSQL("CREATE TABLE feed(seq INTEGER PRIMARY KEY AUTOINCREMENT,id INTEGER NOT NULL,deleted INTEGER NOT NULL CHECK(deleted IN(0,1)))");
            db.execSQL("CREATE INDEX feed_last ON feed(id,seq DESC)");
            db.execSQL("CREATE TRIGGER feed_add AFTER INSERT ON recuerdos BEGIN INSERT INTO feed(id,deleted) VALUES(NEW.id,0);END");
            db.execSQL("CREATE TRIGGER feed_del AFTER DELETE ON recuerdos BEGIN INSERT INTO feed(id,deleted) VALUES(OLD.id,1);END");
            db.execSQL("CREATE TRIGGER feed_edit AFTER UPDATE ON recuerdos WHEN OLD.id IS NOT NEW.id OR OLD.frase IS NOT NEW.frase OR OLD.emocion IS NOT NEW.emocion OR OLD.intensidad IS NOT NEW.intensidad OR OLD.etiquetas IS NOT NEW.etiquetas OR OLD.binario IS NOT NEW.binario OR OLD.timestamp IS NOT NEW.timestamp BEGIN INSERT INTO feed(id,deleted) SELECT OLD.id,1 WHERE OLD.id IS NOT NEW.id; INSERT INTO feed(id,deleted) VALUES(NEW.id,0);END");
            db.execSQL("INSERT INTO src_meta VALUES(1,?,1)",new Object[]{epoch});
            db.execSQL("INSERT INTO feed(id,deleted) SELECT id,0 FROM recuerdos ORDER BY id");db.setTransactionSuccessful();return epoch;
        }finally{db.endTransaction();}
    }
    Watermark watermark(){try(Cursor c=db.rawQuery("SELECT epoch,ready,("+seqQuery+") FROM src_meta WHERE singleton=1",null)){if(!c.moveToFirst())throw new IllegalStateException("source migration missing");return new Watermark(c.getString(0),c.getLong(2),c.getInt(1)!=0);}}
    static class Page {final Watermark watermark;final List<Change> receipts;Page(Watermark w,List<Change> r){watermark=w;receipts=Collections.unmodifiableList(new ArrayList<>(r));}}
    /** One coherent source snapshot; older intermediate changes are explicitly superseded, never silently dropped. */
    Page readPage(long after){
        db.beginTransactionNonExclusive();try{
            Watermark w=watermark();if(!w.restoreComplete)return null;ArrayList<Change> out=new ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT seq,id,deleted FROM feed WHERE seq>? ORDER BY seq LIMIT "+PAGE,new String[]{Long.toString(after)})){
                while(c.moveToNext()){
                    long seq=c.getLong(0),id=c.getLong(1);boolean deleted=c.getInt(2)!=0;
                    long latest=DatabaseUtils.longForQuery(db,"SELECT max(seq) FROM feed WHERE id=?",new String[]{Long.toString(id)});
                    if(latest!=seq){out.add(new Change(seq,id,Kind.SUPERSEDED,null));continue;}
                    String fp=readFingerprint(id);
                    if(deleted!=(fp==null))throw new IllegalStateException("Source receipt mismatch");
                    out.add(new Change(seq,id,deleted?Kind.DELETE:Kind.UPSERT,fp));
                }
            }
            db.setTransactionSuccessful();return new Page(w,out);
        }finally{db.endTransaction();}
    }
    Change current(long id){
        db.beginTransactionNonExclusive();try{
            try(Cursor c=db.rawQuery("SELECT seq,deleted FROM feed WHERE id=? ORDER BY seq DESC LIMIT 1",new String[]{Long.toString(id)})){
                if(!c.moveToFirst())return null;String fp=readFingerprint(id);boolean deleted=c.getInt(1)!=0;if(deleted!=(fp==null))return null;
                Change match=new Change(c.getLong(0),id,deleted?Kind.DELETE:Kind.UPSERT,fp);db.setTransactionSuccessful();return match;
            }
        }finally{db.endTransaction();}
    }
    private String readFingerprint(long id){
        try(Cursor c=db.rawQuery("SELECT id,frase,emocion,intensidad,etiquetas,binario,timestamp FROM recuerdos WHERE id=?",new String[]{Long.toString(id)})){
            if(!c.moveToFirst())return null;
            try{MessageDigest d=MessageDigest.getInstance("SHA-256");for(int i=0;i<7;i++){if(c.isNull(i)){d.update((byte)0);continue;}d.update((byte)1);byte[] b=c.getString(i).getBytes(StandardCharsets.UTF_8);d.update(ByteBuffer.allocate(4).putInt(b.length).array());d.update(b);}StringBuilder hex=new StringBuilder();for(byte b:d.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));return hex.toString();}
            catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
        }
    }
    long count(){return DatabaseUtils.longForQuery(db,"SELECT count(*) FROM recuerdos",null);}
    @Override public void close(){db.close();}
}
