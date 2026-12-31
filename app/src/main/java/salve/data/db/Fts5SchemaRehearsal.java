package salve.data.db;
import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;

/** Rehearsal only. The caller must be a dedicated throwaway Room fixture.
 * Room owns the transaction: failure aborts all DDL and preserves the old index. */
public final class Fts5SchemaRehearsal {
 private Fts5SchemaRehearsal(){}
 private static final String[] TRIGGERS={
  "CREATE TRIGGER salve_fts5_insert AFTER INSERT ON recuerdos BEGIN INSERT INTO recuerdos_fts(rowid,frase) VALUES(new.id,new.frase); END",
  "CREATE TRIGGER salve_fts5_delete AFTER DELETE ON recuerdos BEGIN INSERT INTO recuerdos_fts(recuerdos_fts,rowid,frase) VALUES('delete',old.id,old.frase); END",
  "CREATE TRIGGER salve_fts5_update AFTER UPDATE ON recuerdos BEGIN INSERT INTO recuerdos_fts(recuerdos_fts,rowid,frase) VALUES('delete',old.id,old.frase); INSERT INTO recuerdos_fts(rowid,frase) VALUES(new.id,new.frase); END"
 };
 static Migration migration(int failAfter){
  return new Migration(8,9){
   @Override public void migrate(@NonNull SQLiteConnection db){replace(db,failAfter);}
  };
 }
 static void create(SQLiteConnection db){
  exec(db,"CREATE VIRTUAL TABLE recuerdos_fts USING fts5(frase, tokenize=unicode61, content='recuerdos', content_rowid='id')");
  for(String sql:TRIGGERS)exec(db,sql);
  exec(db,"INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('integrity-check',1)");
 }
 static void replace(SQLiteConnection db,int failAfter){
  java.util.ArrayList<String> statements=new java.util.ArrayList<>();
  statements.add("CREATE VIRTUAL TABLE recuerdos_fts5 USING fts5(frase, tokenize=unicode61, content='recuerdos', content_rowid='id')");
  statements.add("INSERT INTO recuerdos_fts5(recuerdos_fts5) VALUES('rebuild')");
  statements.add("INSERT INTO recuerdos_fts5(recuerdos_fts5,rank) VALUES('integrity-check',1)");
  for(String suffix:new String[]{"BEFORE_UPDATE","BEFORE_DELETE","AFTER_UPDATE","AFTER_INSERT"})statements.add("DROP TRIGGER IF EXISTS room_fts_content_sync_recuerdos_fts_"+suffix);
  statements.add("DROP TABLE recuerdos_fts");
  statements.add("ALTER TABLE recuerdos_fts5 RENAME TO recuerdos_fts");
  java.util.Collections.addAll(statements,TRIGGERS);
  statements.add("INSERT INTO recuerdos_fts(recuerdos_fts,rank) VALUES('integrity-check',1)");
  for(int i=0;i<statements.size();i++){exec(db,statements.get(i));if(i==failAfter)throw new IllegalStateException("Synthetic failure point");}
 }
 static Migration reverse(){
  return new Migration(9,8){
   @Override public void migrate(@NonNull SQLiteConnection db){
    for(String name:new String[]{"salve_fts5_insert","salve_fts5_delete","salve_fts5_update"})exec(db,"DROP TRIGGER IF EXISTS "+name);
    exec(db,"DROP TABLE recuerdos_fts");
    exec(db,"CREATE VIRTUAL TABLE IF NOT EXISTS `recuerdos_fts` USING FTS4(`frase` TEXT, tokenize=unicode61, content=`recuerdos`)");
    exec(db,"INSERT INTO recuerdos_fts(recuerdos_fts) VALUES('rebuild')");
    exec(db,"CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_recuerdos_fts_BEFORE_UPDATE BEFORE UPDATE ON `recuerdos` BEGIN DELETE FROM `recuerdos_fts` WHERE `docid`=OLD.`rowid`; END");
    exec(db,"CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_recuerdos_fts_BEFORE_DELETE BEFORE DELETE ON `recuerdos` BEGIN DELETE FROM `recuerdos_fts` WHERE `docid`=OLD.`rowid`; END");
    exec(db,"CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_recuerdos_fts_AFTER_UPDATE AFTER UPDATE ON `recuerdos` BEGIN INSERT INTO `recuerdos_fts`(`docid`, `frase`) VALUES (NEW.`rowid`, NEW.`frase`); END");
    exec(db,"CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_recuerdos_fts_AFTER_INSERT AFTER INSERT ON `recuerdos` BEGIN INSERT INTO `recuerdos_fts`(`docid`, `frase`) VALUES (NEW.`rowid`, NEW.`frase`); END");
   }
  };
 }
 static void exec(SQLiteConnection db,String sql){try(SQLiteStatement s=db.prepare(sql)){s.step();}}
}
