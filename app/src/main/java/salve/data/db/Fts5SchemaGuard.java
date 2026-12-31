package salve.data.db;

import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import java.util.*;

/** Schema check for the custom FTS5 external-content index, not for canonical memory.
 * Room validates its ordinary entities; this check validates the manually maintained
 * virtual table and triggers. No modification, fallback deletion or owner-data log. */
public final class Fts5SchemaGuard {
 private static final String TABLE = "CREATE VIRTUAL TABLE recuerdos_fts USING fts5(frase, tokenize=unicode61, content='recuerdos', content_rowid='id')";
 private static final Map<String,String> TRIGGERS;
 static {
  Map<String,String> t=new LinkedHashMap<>();
  t.put("salve_fts5_insert","CREATE TRIGGER salve_fts5_insert AFTER INSERT ON recuerdos BEGIN INSERT INTO recuerdos_fts(rowid,frase) VALUES(new.id,new.frase); END");
  t.put("salve_fts5_delete","CREATE TRIGGER salve_fts5_delete AFTER DELETE ON recuerdos BEGIN INSERT INTO recuerdos_fts(recuerdos_fts,rowid,frase) VALUES('delete',old.id,old.frase); END");
  t.put("salve_fts5_update","CREATE TRIGGER salve_fts5_update AFTER UPDATE ON recuerdos BEGIN INSERT INTO recuerdos_fts(recuerdos_fts,rowid,frase) VALUES('delete',old.id,old.frase); INSERT INTO recuerdos_fts(rowid,frase) VALUES(new.id,new.frase); END");
  TRIGGERS=Collections.unmodifiableMap(t);
 }
 private static String normalize(String s){return s==null?"":s.replace("\"","").replace("`","").replace("'","").replaceAll("\\s+","").toLowerCase(Locale.ROOT);}
 public static void verify(SQLiteConnection connection){
  if(connection==null)throw new IllegalArgumentException("Connection unavailable");
  String table=definition(connection,"table","recuerdos_fts");
  if(!normalize(TABLE).equals(normalize(table)))throw new IllegalStateException("FTS5 schema unavailable");
  for(Map.Entry<String,String> e:TRIGGERS.entrySet())
   if(!normalize(e.getValue()).equals(normalize(definition(connection,"trigger",e.getKey()))))
    throw new IllegalStateException("FTS5 synchronization trigger unavailable");
  try(SQLiteStatement s=connection.prepare("SELECT COUNT(*) FROM sqlite_master WHERE name IN ('recuerdos_fts_segments','recuerdos_fts_segdir','recuerdos_fts_stat')")){
   if(!s.step()||s.getInt(0)!=0)throw new IllegalStateException("Obsolete index present");
  }
 }
 private static String definition(SQLiteConnection db,String type,String name){
  try(SQLiteStatement s=db.prepare("SELECT sql FROM sqlite_master WHERE type=? AND name=?")){
   s.bindText(1,type);s.bindText(2,name);return s.step()&&!s.isNull(0)?s.getText(0):"";
  }
 }
 public static void verifySupport(androidx.sqlite.db.SupportSQLiteDatabase db){
  if(db==null)throw new IllegalArgumentException("Connection unavailable");
  if(!normalize(TABLE).equals(normalize(definitionSupport(db,"table","recuerdos_fts"))))throw new IllegalStateException("FTS5 schema unavailable");
  for(Map.Entry<String,String> e:TRIGGERS.entrySet())
   if(!normalize(e.getValue()).equals(normalize(definitionSupport(db,"trigger",e.getKey()))))
    throw new IllegalStateException("FTS5 synchronization trigger unavailable");
  try(android.database.Cursor c=db.query("SELECT COUNT(*) FROM sqlite_master WHERE name IN ('recuerdos_fts_segments','recuerdos_fts_segdir','recuerdos_fts_stat')")){
   if(!c.moveToFirst()||c.getInt(0)!=0)throw new IllegalStateException("Obsolete index present");
  }
 }
 private static String definitionSupport(androidx.sqlite.db.SupportSQLiteDatabase db,String type,String name){
  try(android.database.Cursor c=db.query(new androidx.sqlite.db.SimpleSQLiteQuery("SELECT sql FROM sqlite_master WHERE type=? AND name=?",new Object[]{type,name}))){
   return c.moveToFirst()&&!c.isNull(0)?c.getString(0):"";
  }
 }
 private Fts5SchemaGuard(){}
}
