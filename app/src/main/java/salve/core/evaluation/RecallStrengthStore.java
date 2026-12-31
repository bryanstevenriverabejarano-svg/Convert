package salve.core.evaluation;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.util.function.BooleanSupplier;

/** Synthetic-only local store. Production must bind source journal and exact verified receipt to a transaction. */
public final class RecallStrengthStore implements AutoCloseable {
    private final SQLiteDatabase db;
    private final String epoch;
    public RecallStrengthStore(File file,String epoch){
        if(file==null||!file.getName().matches("shadow-practice-[a-zA-Z0-9_-]+\\.db")||epoch==null||!epoch.matches("[a-zA-Z0-9_-]{1,80}"))throw new IllegalArgumentException("Invalid experiment namespace");
        this.epoch=epoch;db=SQLiteDatabase.openOrCreateDatabase(file,null);
        try{
            db.beginTransactionNonExclusive();try{
                db.execSQL("CREATE TABLE IF NOT EXISTS practice_meta (singleton INTEGER PRIMARY KEY CHECK(singleton=1),epoch TEXT NOT NULL)");
                db.execSQL("CREATE TABLE IF NOT EXISTS practice_row (id INTEGER PRIMARY KEY, rev INTEGER NOT NULL, deleted INTEGER NOT NULL CHECK(deleted IN(0,1)), seq INTEGER NOT NULL, last_review INTEGER NOT NULL, spaced INTEGER NOT NULL, contexts INTEGER NOT NULL, failures INTEGER NOT NULL)");
                db.execSQL("INSERT OR IGNORE INTO practice_meta VALUES(1,?)",new Object[]{epoch});
                try(Cursor c=db.rawQuery("SELECT epoch FROM practice_meta WHERE singleton=1",null)){if(!c.moveToFirst()||!epoch.equals(c.getString(0)))throw new IllegalStateException("Different source epoch; do not reuse derived metadata");}
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
        }catch(RuntimeException invalid){db.close();throw invalid;}
    }
    private static class Row{final RecallStrength state;final boolean deleted;Row(RecallStrength s,boolean d){state=s;deleted=d;}}
    private Row read(long id){try(Cursor c=db.rawQuery("SELECT rev,deleted,seq,last_review,spaced,contexts,failures FROM practice_row WHERE id=?",new String[]{Long.toString(id)})){
        if(!c.moveToFirst())return null;return new Row(new RecallStrength(c.getLong(0),c.getLong(2),c.getLong(3),c.getInt(4),c.getInt(5),c.getInt(6)),c.getInt(1)!=0);
    }}
    private void save(long id,RecallStrength s,boolean deleted){ContentValues v=new ContentValues();v.put("id",id);v.put("rev",s.revision);v.put("deleted",deleted?1:0);v.put("seq",s.lastSeq);v.put("last_review",s.lastVerified);v.put("spaced",s.spaced);v.put("contexts",s.contexts);v.put("failures",s.failures);if(db.insertWithOnConflict("practice_row",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new IllegalStateException("Practice write failed");}
    private boolean gate(BooleanSupplier allowed){try{return allowed!=null&&allowed.getAsBoolean();}catch(RuntimeException e){return false;}}
    /** Source mutation version MUST be a durable receipt, not a local record timestamp or an assistant assertion. */
    public synchronized boolean observeSource(long id,long revision,boolean deleted,BooleanSupplier sourceReceipt){
        if(id<=0||revision<0||!gate(sourceReceipt))return false;
        db.beginTransactionNonExclusive();try{
            Row current=read(id);if(current!=null&&revision<current.state.revision){db.setTransactionSuccessful();return false;}
            if(current!=null&&revision==current.state.revision){if(current.deleted!=deleted)throw new IllegalStateException("Conflicting source revision");db.setTransactionSuccessful();return false;}
            if(!gate(sourceReceipt))return false;save(id,new RecallStrength(revision),deleted);if(!gate(sourceReceipt))return false;db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    /** Never count a mere lookup, generation, replay, stale source or unverified outcome. */
    public synchronized boolean practice(long id,long revision,long sequence,long now,int context,boolean outcomeVerified,boolean success,BooleanSupplier sourceCurrent){
        if(id<=0||!outcomeVerified||!gate(sourceCurrent))return false;
        db.beginTransactionNonExclusive();try{
            Row row=read(id);if(row==null||row.deleted||row.state.revision!=revision){db.setTransactionSuccessful();return false;}
            RecallStrength next=row.state.receive(sequence,revision,now,context,true,gate(sourceCurrent),success);if(next==row.state||!gate(sourceCurrent)){db.setTransactionSuccessful();return false;}
            save(id,next,false);if(!gate(sourceCurrent))return false;db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    synchronized RecallStrength view(long id,long revision,BooleanSupplier sourceCurrent){if(!gate(sourceCurrent))return null;Row row=read(id);return row!=null&&!row.deleted&&row.state.revision==revision&&gate(sourceCurrent)?row.state:null;}
    public synchronized long rowCount(){return DatabaseUtils.longForQuery(db,"SELECT COUNT(*) FROM practice_row",null);}
    @Override public synchronized void close(){db.close();}
}
