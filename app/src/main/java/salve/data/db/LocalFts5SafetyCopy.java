package salve.data.db;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.function.LongSupplier;

/** Local owner-authorized preflight snapshot for the v8 to v9 migration.
 * The copy never leaves app-private no-backup storage. No memory rows are changed.
 * Existing verified copy is replaced only after a stable, complete, checked snapshot. */
public final class LocalFts5SafetyCopy {
 private static final String[] TABLES={"recuerdos","reflexiones","misiones","plugins","sync_events","knowledge_nodes","knowledge_relations","memory_sync_state","agent_research_tasks","agent_control","agent_runs","agent_subscriptions","agent_tool_stats"};
 public static final class Result {
  public final int memories,tables; public final long bytes;
  Result(int memories,int tables,long bytes){this.memories=memories;this.tables=tables;this.bytes=bytes;}
 }
 private static final class Signature {
  final byte[] digest;final int memories;
  Signature(byte[] digest,int memories){this.digest=digest;this.memories=memories;}
  boolean matches(Signature s){return memories==s.memories&&MessageDigest.isEqual(digest,s.digest);}
 }
 @FunctionalInterface interface Read { Cursor query(String sql); }
 private LocalFts5SafetyCopy(){}
 private static void guard(LongSupplier owner,long stamp){
  if(owner==null||stamp<=0||owner.getAsLong()!=stamp)throw new IllegalStateException("Owner session unavailable");
 }
 public static Result create(Context context,LongSupplier owner,long stamp)throws Exception{
  guard(owner,stamp);
  File root=new File(context.getNoBackupFilesDir(),"continuity/pre-fts5");
  SupportSQLiteDatabase source=MemoriaDatabase.getInstance(context).getOpenHelper().getWritableDatabase();
  return createChecked(source,root,owner,stamp);
 }
 /** Fixture runner may use another app-private directory; callers cannot pick a destination in UI. */
 static Result createChecked(SupportSQLiteDatabase source,File root,LongSupplier owner,long stamp)throws Exception{
  guard(owner,stamp);
  if(source==null||source.getVersion()!=8||source.inTransaction())throw new IllegalStateException("Source not ready");
  if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Backup directory unavailable");
  File canonicalRoot=root.getCanonicalFile();
  File target=new File(canonicalRoot,"memory-v8.db"),tmp=File.createTempFile("memory-v8-", ".tmp",canonicalRoot);
  if(!tmp.getCanonicalFile().getParentFile().equals(canonicalRoot)||!target.getCanonicalFile().getParentFile().equals(canonicalRoot))
   throw new IOException("Invalid snapshot path");
  try{
   long sourceBytes=new File(source.getPath()).length();
   if(sourceBytes<=0||sourceBytes>(Long.MAX_VALUE-16*1024*1024L)/2||canonicalRoot.getUsableSpace()<2*sourceBytes+16*1024*1024L)
    throw new IOException("Not enough free space for safe snapshot");
   Signature before=signature(source::query,owner,stamp);
   if(!tmp.delete())throw new IOException("Snapshot preparation unavailable");
   guard(owner,stamp);
   source.execSQL("VACUUM INTO '"+tmp.getAbsolutePath().replace("'","''")+"'");
   guard(owner,stamp);
   Signature copy;
   try(SQLiteDatabase restored=SQLiteDatabase.openDatabase(tmp.getPath(),null,SQLiteDatabase.OPEN_READONLY)){
    if(restored.getVersion()!=8)throw new IOException("Unexpected snapshot version");
    try(Cursor check=restored.rawQuery("PRAGMA integrity_check",null)){if(!check.moveToFirst()||!"ok".equalsIgnoreCase(check.getString(0))||check.moveToNext())throw new IOException("Snapshot integrity failed");}
    copy=signature(q->restored.rawQuery(q,null),owner,stamp);
   }
   Signature after=signature(source::query,owner,stamp);
   if(!before.matches(copy)||!after.matches(copy))throw new IOException("Source changed during backup; retry");
   guard(owner,stamp);
   Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   return new Result(copy.memories,TABLES.length,target.length());
  }finally{if(tmp.isFile())tmp.delete();}
 }
 private static Signature signature(Read read,LongSupplier owner,long stamp)throws Exception{
  MessageDigest hash=MessageDigest.getInstance("SHA-256");int count=0;
  for(String table:TABLES){
   guard(owner,stamp);add(hash,table.getBytes(StandardCharsets.UTF_8));
   try(Cursor c=read.query("SELECT * FROM "+table+" ORDER BY 1")){
    for(String col:c.getColumnNames())add(hash,col.getBytes(StandardCharsets.UTF_8));
    int rows=0;
    while(c.moveToNext()){
     if((rows++&63)==0)guard(owner,stamp);
     hash.update((byte)0x7e);
     for(int i=0;i<c.getColumnCount();i++){
      int type=c.getType(i);hash.update((byte)type);
      switch(type){
       case Cursor.FIELD_TYPE_NULL:break;
       case Cursor.FIELD_TYPE_INTEGER:add(hash,ByteBuffer.allocate(8).putLong(c.getLong(i)).array());break;
       case Cursor.FIELD_TYPE_FLOAT:add(hash,ByteBuffer.allocate(8).putLong(Double.doubleToLongBits(c.getDouble(i))).array());break;
       case Cursor.FIELD_TYPE_STRING:add(hash,c.getString(i).getBytes(StandardCharsets.UTF_8));break;
       case Cursor.FIELD_TYPE_BLOB:add(hash,c.getBlob(i));break;
       default:throw new IOException("Unsupported snapshot field");
      }
     }
    }
    add(hash,ByteBuffer.allocate(4).putInt(rows).array());
    if("recuerdos".equals(table))count=rows;
   }
  }
  guard(owner,stamp);return new Signature(hash.digest(),count);
 }
 private static void add(MessageDigest hash,byte[] data){hash.update(ByteBuffer.allocate(4).putInt(data.length).array());hash.update(data);}
}
