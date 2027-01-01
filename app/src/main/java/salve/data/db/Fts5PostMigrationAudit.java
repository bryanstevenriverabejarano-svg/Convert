package salve.data.db;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.room.support.RoomSupportSQLite;
import androidx.sqlite.db.SupportSQLiteDatabase;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.LongSupplier;

/** Explicit owner-only post-migration diagnostic. No raw fields or identifiers
 * leave the app, no restore/deletion, and no canonical edits. */
public final class Fts5PostMigrationAudit {
 static final String[] TABLES={"recuerdos","reflexiones","misiones","plugins","sync_events","knowledge_nodes","knowledge_relations","memory_sync_state","agent_research_tasks","agent_control","agent_runs","agent_subscriptions","agent_tool_stats"};
 /** Only aggregate counts and fixed schema names; no raw values, row IDs or digests leave the audit. */
 public static final class TableDelta {
  public final String table;
  public final int beforeRows,currentRows;
  public final boolean unchanged;
  private TableDelta(String table,int beforeRows,int currentRows,boolean unchanged){
   this.table=table;this.beforeRows=beforeRows;this.currentRows=currentRows;this.unchanged=unchanged;
  }
 }
 public static final class Result {
  public final int before,current,unchanged,changed,missing,added,unchangedTables,totalTables;
  public final List<TableDelta> tables;
  Result(int before,int current,int unchanged,int changed,int missing,int added,List<TableDelta> tables){
   this.before=before;this.current=current;this.unchanged=unchanged;this.changed=changed;this.missing=missing;this.added=added;
   this.tables=Collections.unmodifiableList(new ArrayList<>(tables));int same=0;
   for(TableDelta entry:this.tables)if(entry.unchanged)same++;
   unchangedTables=same;totalTables=this.tables.size();
  }
  public String changedTableSummary(){
   StringBuilder out=new StringBuilder();
   for(TableDelta entry:tables)if(!entry.unchanged){
    if(out.length()>0)out.append("; ");out.append(entry.table).append(": ").append(entry.beforeRows).append(" → ").append(entry.currentRows);
    if(entry.beforeRows==entry.currentRows)out.append(" (contenido diferente)");
   }
   return out.length()==0?"Ninguna":out.toString();
  }
 }
 private static final class Fingerprint {
  final byte[] digest;final int rows;
  Fingerprint(byte[] digest,int rows){this.digest=digest;this.rows=rows;}
 }
 @FunctionalInterface interface Read{Cursor query(String sql);}
 private Fts5PostMigrationAudit(){}
 private static void guard(LongSupplier owner,long stamp){
  if(owner==null||stamp<=0||owner.getAsLong()!=stamp)throw new IllegalStateException("Owner session unavailable");
 }
 public static Result verify(Context c,LongSupplier owner,long stamp)throws Exception{
  guard(owner,stamp);
  File root=new File(c.getNoBackupFilesDir(),"continuity/pre-fts5").getCanonicalFile();
  File backup=new File(root,"memory-v8.db").getCanonicalFile();
  if(!root.equals(backup.getParentFile())||!backup.isFile())throw new IOException("Verified backup unavailable");
  try(SQLiteDatabase old=SQLiteDatabase.openDatabase(backup.getPath(),null,SQLiteDatabase.OPEN_READONLY)){
   return verifyChecked(RoomSupportSQLite.getSupportWrapper(MemoriaDatabase.getInstance(c)),old,owner,stamp);
  }
 }
 static Result verifyChecked(SupportSQLiteDatabase live,SQLiteDatabase old,LongSupplier owner,long stamp)throws Exception{
  guard(owner,stamp);
  if(live==null||old==null||live.getVersion()!=9||old.getVersion()!=8||live.inTransaction())throw new IOException("Unexpected schema");
  integrity(q->old.rawQuery(q,null));guard(owner,stamp);
  live.beginTransaction(); // coherent snapshot; intentionally rollback even the FTS5 diagnostic command
  try{
   Fts5SchemaGuard.verifySupport(live);
   integrity(live::query);
   live.execSQL("INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('integrity-check',1)");
   int unchanged=0,changed=0,missing=0,added=0,before=0,current=0;
   List<TableDelta> deltas=new ArrayList<>(TABLES.length);
   try(Cursor a=old.rawQuery("SELECT * FROM recuerdos ORDER BY id",null);Cursor b=live.query("SELECT * FROM recuerdos ORDER BY id")){
    if(!Arrays.equals(a.getColumnNames(),b.getColumnNames()))throw new IOException("Unexpected columns");
    int ai=a.getColumnIndexOrThrow("id"),bi=b.getColumnIndexOrThrow("id");
    boolean ah=a.moveToNext(),bh=b.moveToNext();int visited=0;
    while(ah||bh){
     if((visited++&63)==0)guard(owner,stamp);
     if(!bh||(ah&&a.getLong(ai)<b.getLong(bi))){before++;missing++;ah=a.moveToNext();}
     else if(!ah||b.getLong(bi)<a.getLong(ai)){current++;added++;bh=b.moveToNext();}
     else{before++;current++;if(MessageDigest.isEqual(row(a),row(b)))unchanged++;else changed++;ah=a.moveToNext();bh=b.moveToNext();}
    }
   }
   deltas.add(new TableDelta("recuerdos",before,current,changed==0&&missing==0&&added==0));
   for(String table:TABLES){
    if("recuerdos".equals(table))continue;guard(owner,stamp);
    Fingerprint a=table(q->old.rawQuery(q,null),table,owner,stamp),b=table(live::query,table,owner,stamp);
    deltas.add(new TableDelta(table,a.rows,b.rows,MessageDigest.isEqual(a.digest,b.digest)));
   }
   guard(owner,stamp);return new Result(before,current,unchanged,changed,missing,added,deltas);
  }finally{live.endTransaction();}
 }
 private static void integrity(Read read)throws IOException{
  try(Cursor c=read.query("PRAGMA integrity_check")){if(!c.moveToFirst()||!"ok".equalsIgnoreCase(c.getString(0))||c.moveToNext())throw new IOException("SQLite integrity check failed");}
 }
 private static Fingerprint table(Read read,String table,LongSupplier owner,long stamp)throws Exception{
  MessageDigest hash=MessageDigest.getInstance("SHA-256");
  try(Cursor c=read.query("SELECT * FROM "+table+" ORDER BY 1")){
   for(String name:c.getColumnNames())add(hash,name.getBytes(StandardCharsets.UTF_8));
   int n=0;
   while(c.moveToNext()){if((n++&63)==0)guard(owner,stamp);add(hash,row(c));}
   add(hash,ByteBuffer.allocate(4).putInt(n).array());
   return new Fingerprint(hash.digest(),n);
  }
 }
 private static byte[] row(Cursor c)throws Exception{
  MessageDigest hash=MessageDigest.getInstance("SHA-256");
  for(int i=0;i<c.getColumnCount();i++){
   int type=c.getType(i);hash.update((byte)type);
   switch(type){
    case Cursor.FIELD_TYPE_NULL:break;
    case Cursor.FIELD_TYPE_INTEGER:add(hash,ByteBuffer.allocate(8).putLong(c.getLong(i)).array());break;
    case Cursor.FIELD_TYPE_FLOAT:add(hash,ByteBuffer.allocate(8).putLong(Double.doubleToLongBits(c.getDouble(i))).array());break;
    case Cursor.FIELD_TYPE_STRING:add(hash,c.getString(i).getBytes(StandardCharsets.UTF_8));break;
    case Cursor.FIELD_TYPE_BLOB:add(hash,c.getBlob(i));break;
    default:throw new IOException("Unsupported field");
   }
  }
  return hash.digest();
 }
 private static void add(MessageDigest hash,byte[] data){hash.update(ByteBuffer.allocate(4).putInt(data.length).array());hash.update(data);}
}
