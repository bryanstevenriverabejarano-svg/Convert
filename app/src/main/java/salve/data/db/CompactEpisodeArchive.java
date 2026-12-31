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
public final class CompactEpisodeArchive implements AutoCloseable {
    private static final int MAX_TEXT = 2 * 1024 * 1024;
    private static final String SHARED = "(etiquetas IS NULL OR (instr(etiquetas, '\"manifiesto\"') = 0 AND instr(etiquetas, '\"identidad_creativa\"') = 0 AND instr(etiquetas, '\"investigacion_publica\"') = 0 AND instr(etiquetas, '\"fuentes_externas\"') = 0 AND instr(etiquetas, '\"sintesis_agente\"') = 0))";
    private final SQLiteConnection db;

    public static final class Episode {
        public final long id, timestamp;
        public final int intensidad;
        public final String frase, emocion, etiquetas, binario;
        public Episode(long id,long timestamp,String frase,String emocion,int intensidad,String etiquetas,String binario) {
            if(id<=0) throw new IllegalArgumentException("Invalid id");
            this.id=id;this.timestamp=timestamp;this.frase=frase;this.emocion=emocion;
            this.intensidad=intensidad;this.etiquetas=etiquetas;this.binario=binario;
        }
    }

    /** Test-only path supplied by a controlled caller; never point at the production Room file. */
    CompactEpisodeArchive(File path) throws IOException {
        this(openFresh(path));
    }
    private static SQLiteConnection openFresh(File path)throws IOException{
        if(path==null||!path.getName().startsWith("experimental-compact-")||!path.getName().endsWith(".sqlite")||!path.createNewFile())throw new IOException("Fresh experimental file required");
        return new BundledSQLiteDriver().open(path.getCanonicalPath());
    }
    static CompactEpisodeArchive forVolatileAudit(){return new CompactEpisodeArchive(new BundledSQLiteDriver().open(":memory:"));}
    private CompactEpisodeArchive(SQLiteConnection connection){
        db=connection;
        try {
            exec("PRAGMA foreign_keys=ON");
            exec("CREATE TABLE IF NOT EXISTS archive(id INTEGER PRIMARY KEY, timestamp INTEGER NOT NULL, frase BLOB, sha BLOB, emocion TEXT, intensidad INTEGER NOT NULL, etiquetas TEXT, binario BLOB, binario_sha BLOB)");
            exec("CREATE VIRTUAL TABLE IF NOT EXISTS episode_index USING fts5(frase, tokenize=unicode61, content='',contentless_delete=1)");
        } catch(RuntimeException failure) { db.close();throw failure; }
    }

    public synchronized void put(Episode e) throws IOException {
        putBatch(java.util.Collections.singletonList(e));
    }

    /** Bounded atomic batch for a shadow import; any failure aborts all rows. */
    public synchronized void putBatch(List<Episode> episodes) throws IOException {
        if(episodes==null||episodes.isEmpty()||episodes.size()>256)throw new IllegalArgumentException("Invalid batch");
        exec("BEGIN IMMEDIATE");
        try {
            for(Episode e:episodes)insertRows(e);
            exec("COMMIT");
        } catch(RuntimeException | IOException ex) {rollback(ex);throw ex;}
    }

    private void insertRows(Episode e) throws IOException {
        byte[] text=bytes(e.frase), binary=bytes(e.binario);
        byte[] packed=pack(text), packedBinary=pack(binary);
        deleteRows(e.id);
        try(SQLiteStatement s=db.prepare("INSERT INTO archive VALUES (?,?,?,?,?,?,?,?,?)")) {
            s.bindLong(1,e.id);s.bindLong(2,e.timestamp);bind(s,3,packed);bind(s,4,digest(text));
            bind(s,5,e.emocion);s.bindLong(6,e.intensidad);bind(s,7,e.etiquetas);bind(s,8,packedBinary);bind(s,9,digest(binary));s.step();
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

    public synchronized Episode get(long id) throws IOException {
        try(SQLiteStatement s=db.prepare("SELECT id,timestamp,frase,sha,emocion,intensidad,etiquetas,binario,binario_sha FROM archive WHERE id=?")) {
            s.bindLong(1,id);if(!s.step())return null;
            return new Episode(s.getLong(0),s.getLong(1),unpack(blob(s,2),blob(s,3)),str(s,4),s.getInt(5),str(s,6),unpack(blob(s,7),blob(s,8)));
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
    private static byte[] bytes(String s) throws IOException {if(s==null)return null;if(s.length()>MAX_TEXT)throw new IOException("Episode exceeds bound");ByteBuffer encoded=StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(s));if(encoded.remaining()>MAX_TEXT)throw new IOException("Episode exceeds bound");byte[] b=new byte[encoded.remaining()];encoded.get(b);return b;}
    private static byte[] pack(byte[] b)throws IOException{if(b==null)return null;ByteArrayOutputStream out=new ByteArrayOutputStream();try(DeflaterOutputStream z=new DeflaterOutputStream(out)){z.write(b);}return out.toByteArray();}
    private static String unpack(byte[] b,byte[] expected)throws IOException {
        if(b==null){if(expected!=null)throw new IOException("Digest mismatch");return null;}
        if(expected==null)throw new IOException("Digest missing");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InflaterInputStream z=new InflaterInputStream(new ByteArrayInputStream(b))){byte[] buf=new byte[8192];int n;while((n=z.read(buf))!=-1){if(out.size()+n>MAX_TEXT)throw new IOException("Episode exceeds bound");out.write(buf,0,n);}}
        byte[] data=out.toByteArray();if(!MessageDigest.isEqual(digest(data),expected))throw new IOException("Digest mismatch");return new String(data,StandardCharsets.UTF_8);
    }
    private static byte[] digest(byte[] b){if(b==null)return null;try{return MessageDigest.getInstance("SHA-256").digest(b);}catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static void bind(SQLiteStatement s,int i,byte[] b){if(b==null)s.bindNull(i);else s.bindBlob(i,b);}
    private static void bind(SQLiteStatement s,int i,String v){if(v==null)s.bindNull(i);else s.bindText(i,v);}
    private static byte[] blob(SQLiteStatement s,int i){return s.isNull(i)?null:s.getBlob(i);}
    private static String str(SQLiteStatement s,int i){return s.isNull(i)?null:s.getText(i);}
}