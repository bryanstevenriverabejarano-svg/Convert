package salve.data.db;

import android.database.Cursor;
import androidx.sqlite.db.SupportSQLiteDatabase;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.function.LongSupplier;

/** Laboratory only, never wired to Salve's runtime. Optimize derived FTS5 segments, no canonical changes. */
final class Fts5IndexMaintenanceLab {
 static final class Result {
  final boolean optimized; final int before,after;
  Result(boolean optimized,int before,int after){this.optimized=optimized;this.before=before;this.after=after;}
 }
 static Result optimize(SupportSQLiteDatabase db,LongSupplier session,long stamp,boolean idle,int threshold,Runnable afterCommand)throws Exception{
  guard(session,stamp);
  if(db.getVersion()!=9||db.inTransaction()||threshold<2)throw new IllegalStateException("Unavailable");
  if(!idle)return new Result(false,-1,-1);
  db.beginTransaction();
  try{
   guard(session,stamp);Fts5SchemaGuard.verifySupport(db);
   int before=segments(db);
   if(before<threshold)return new Result(false,before,before);
   byte[] original=digest(db,session,stamp);
   db.execSQL("INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('integrity-check',1)");
   guard(session,stamp);
   db.execSQL("INSERT INTO recuerdos_fts(recuerdos_fts) VALUES('optimize')");
   if(afterCommand!=null)afterCommand.run();
   guard(session,stamp);
   db.execSQL("INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('integrity-check',1)");
   int after=segments(db);
   if(after>before||!MessageDigest.isEqual(original,digest(db,session,stamp)))throw new IllegalStateException("Regression");
   guard(session,stamp);db.setTransactionSuccessful();return new Result(true,before,after);
  }finally{db.endTransaction();}
 }
 static int segments(SupportSQLiteDatabase db){try(Cursor c=db.query("SELECT COUNT(DISTINCT segid) FROM recuerdos_fts_idx")){if(!c.moveToFirst())throw new IllegalStateException();return c.getInt(0);}}
 static void guard(LongSupplier s,long stamp){if(s==null||stamp<=0||s.getAsLong()!=stamp)throw new IllegalStateException("Invalid session");}
 static byte[] digest(SupportSQLiteDatabase db,LongSupplier s,long stamp)throws Exception{
  MessageDigest hash=MessageDigest.getInstance("SHA-256");
  for(String table:Fts5PostMigrationAudit.TABLES){
   add(hash,table.getBytes(StandardCharsets.UTF_8));
   try(Cursor c=db.query("SELECT * FROM "+table+" ORDER BY 1")){
    for(String name:c.getColumnNames())add(hash,name.getBytes(StandardCharsets.UTF_8));
    int count=0;
    while(c.moveToNext()){
     if((count++&63)==0)guard(s,stamp);
     for(int i=0;i<c.getColumnCount();i++){
      int type=c.getType(i);hash.update((byte)type);
      switch(type){
       case Cursor.FIELD_TYPE_NULL:break;
       case Cursor.FIELD_TYPE_INTEGER:add(hash,ByteBuffer.allocate(8).putLong(c.getLong(i)).array());break;
       case Cursor.FIELD_TYPE_FLOAT:add(hash,ByteBuffer.allocate(8).putLong(Double.doubleToLongBits(c.getDouble(i))).array());break;
       case Cursor.FIELD_TYPE_STRING:add(hash,c.getString(i).getBytes(StandardCharsets.UTF_8));break;
       case Cursor.FIELD_TYPE_BLOB:add(hash,c.getBlob(i));break;
       default:throw new IllegalStateException("Unsupported field");
      }
     }
    }
    add(hash,ByteBuffer.allocate(4).putInt(count).array());
   }
  }
  return hash.digest();
 }
 private static void add(MessageDigest hash,byte[] data){hash.update(ByteBuffer.allocate(4).putInt(data.length).array());hash.update(data);}
}
