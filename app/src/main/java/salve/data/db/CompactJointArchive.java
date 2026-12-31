package salve.data.db;

import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.nio.CharBuffer;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Experimental, opt-in shadow archive. Never opens or migrates Room's live database.
 * The caller must supply an independent file and already-authorized episode snapshots.
 * Not a replacement for existing memory or synchronization until parity is established.
 */
final class CompactJointArchive implements AutoCloseable {
    private static final int MAX_TEXT = 2 * 1024 * 1024;
    private static final String SHARED = "(etiquetas IS NULL OR (instr(etiquetas, '\"manifiesto\"') = 0 AND instr(etiquetas, '\"identidad_creativa\"') = 0 AND instr(etiquetas, '\"investigacion_publica\"') = 0 AND instr(etiquetas, '\"fuentes_externas\"') = 0 AND instr(etiquetas, '\"sintesis_agente\"') = 0))";
    private final SQLiteConnection db;

    CompactJointArchive(){
        db=new BundledSQLiteDriver().open(":memory:");
        try{
            exec("CREATE TABLE archive(id INTEGER PRIMARY KEY, timestamp INTEGER NOT NULL, payload BLOB NOT NULL, sha BLOB NOT NULL, emocion TEXT, intensidad INTEGER NOT NULL, etiquetas TEXT)");
            exec("CREATE VIRTUAL TABLE episode_index USING fts5(frase, tokenize=unicode61, content='',contentless_delete=1)");
        }catch(RuntimeException failure){db.close();throw failure;}
    }

    public synchronized void put(CompactEpisodeArchive.Episode e) throws IOException {
        putBatch(java.util.Collections.singletonList(e));
    }

    /** Bounded atomic batch for a shadow import; any failure aborts all rows. */
    public synchronized void putBatch(List<CompactEpisodeArchive.Episode> episodes) throws IOException {
        if(episodes==null||episodes.isEmpty()||episodes.size()>256)throw new IllegalArgumentException("Invalid batch");
        exec("BEGIN IMMEDIATE");
        try {
            for(CompactEpisodeArchive.Episode e:episodes)insertRows(e);
            exec("COMMIT");
        } catch(RuntimeException | IOException ex) {rollback(ex);throw ex;}
    }

    private void insertRows(CompactEpisodeArchive.Episode e) throws IOException {
        CompactEpisodePayload.Encoded encoded=CompactEpisodePayload.encode(e.frase,e.binario);
        deleteRows(e.id);
        try(SQLiteStatement s=db.prepare("INSERT INTO archive VALUES (?,?,?,?,?,?,?)")) {
            s.bindLong(1,e.id);s.bindLong(2,e.timestamp);s.bindBlob(3,encoded.payload);s.bindBlob(4,encoded.digest);
            bind(s,5,e.emocion);s.bindLong(6,e.intensidad);bind(s,7,e.etiquetas);s.step();
        }
        if(e.frase!=null)try(SQLiteStatement s=db.prepare("INSERT INTO episode_index(rowid,frase) VALUES (?,?)")){s.bindLong(1,e.id);s.bindText(2,e.frase);s.step();}
    }

    public synchronized void delete(long id) {
        exec("BEGIN IMMEDIATE");
        try { deleteRows(id);exec("COMMIT"); }catch(RuntimeException ex){rollback(ex);throw ex;}
    }

    private void deleteRows(long id) {
        try(SQLiteStatement s=db.prepare("DELETE FROM episode_index WHERE rowid=?")){s.bindLong(1,id);s.step();}
        try(SQLiteStatement s=db.prepare("DELETE FROM archive WHERE id=?")){s.bindLong(1,id);s.step();}
    }

    public synchronized CompactEpisodeArchive.Episode get(long id) throws IOException {
        try(SQLiteStatement s=db.prepare("SELECT id,timestamp,payload,sha,emocion,intensidad,etiquetas FROM archive WHERE id=?")) {
            s.bindLong(1,id);if(!s.step())return null;
            CompactEpisodePayload.Decoded decoded=CompactEpisodePayload.decode(s.getBlob(2),s.getBlob(3));
            return new CompactEpisodeArchive.Episode(s.getLong(0),s.getLong(1),decoded.text,str(s,4),s.getInt(5),str(s,6),decoded.binary);
        }
    }

    /** Mirrors the DAO's source filter and chronological sorting. Returns IDs only. */
    public synchronized List<Long> search(String expression,boolean personal,boolean oldest,int limit) {
        if(expression==null||expression.isEmpty()||limit<1||limit>256)throw new IllegalArgumentException("Invalid query");
        String order=oldest?"CASE WHEN timestamp > 0 THEN 0 ELSE 1 END,timestamp ASC,id ASC":"timestamp DESC,id DESC";
        String sql="SELECT a.id FROM episode_index JOIN archive a ON a.id=episode_index.rowid WHERE episode_index MATCH ? AND (?=0 OR "+SHARED+") ORDER BY "+order+" LIMIT ?";
        List<Long> ids=new ArrayList<>();
        try(SQLiteStatement s=db.prepare(sql)){s.bindText(1,expression);s.bindLong(2,personal?1:0);s.bindLong(3,limit);while(s.step())ids.add(s.getLong(0));}
        return ids;
    }

    public synchronized void verifyIntegrity() {
        try(SQLiteStatement s=db.prepare("PRAGMA integrity_check")){if(!s.step()||!"ok".equals(s.getText(0)))throw new IllegalStateException("Integrity check failed");}
        exec("INSERT INTO episode_index(episode_index) VALUES ('integrity-check')");
    }
    public synchronized void compact() {exec("VACUUM");}
    synchronized long allocatedBytes(){return scalar("PRAGMA page_count")*scalar("PRAGMA page_size");}
    private long scalar(String sql){try(SQLiteStatement statement=db.prepare(sql)){if(!statement.step())throw new IllegalStateException("Missing statistic");return statement.getLong(0);}}
    @Override public synchronized void close(){db.close();}
    private void exec(String sql){try(SQLiteStatement s=db.prepare(sql)){s.step();}}
    private void rollback(Exception original){try{exec("ROLLBACK");}catch(RuntimeException e){original.addSuppressed(e);}}
    private static void bind(SQLiteStatement s,int i,String v){if(v==null)s.bindNull(i);else s.bindText(i,v);}
    private static String str(SQLiteStatement s,int i){return s.isNull(i)?null:s.getText(i);}
}