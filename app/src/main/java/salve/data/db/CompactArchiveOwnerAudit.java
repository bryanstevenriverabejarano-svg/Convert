package salve.data.db;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;
import salve.core.memory.MemorySearchQuery;

/** Owner-gated, bounded, in-memory shadow measurement. Never writes the live Room store. */
public final class CompactArchiveOwnerAudit {
    private static final int PAGE=80,MAX_SAMPLE=1600,MAX_CHARS=8*1024*1024,MAX_QUERIES=48;
    private static final String SHARED="(etiquetas IS NULL OR (instr(etiquetas, '\"manifiesto\"') = 0 AND instr(etiquetas, '\"identidad_creativa\"') = 0 AND instr(etiquetas, '\"investigacion_publica\"') = 0 AND instr(etiquetas, '\"fuentes_externas\"') = 0 AND instr(etiquetas, '\"sintesis_agente\"') = 0))";
    private CompactArchiveOwnerAudit(){}
    public static final class Result {
        public final int total,sampled,skipped,exact,queries,matching,jointExact,jointMatching;
        public final long baselineBytes,tierBytes,jointBytes;
        Result(int total,int sampled,int skipped,int exact,int queries,int matching,long baselineBytes,long tierBytes,int jointExact,int jointMatching,long jointBytes){
            this.total=total;this.jointExact=jointExact;this.jointMatching=jointMatching;this.jointBytes=jointBytes;
            this.sampled=sampled;this.skipped=skipped;this.exact=exact;this.queries=queries;
            this.matching=matching;this.baselineBytes=baselineBytes;this.tierBytes=tierBytes;
        }
        public boolean allMatched(){return sampled>0&&exact==sampled&&jointExact==sampled&&queries>0&&queries==matching&&queries==jointMatching;}
        public double savedPercent(){return baselineBytes<=0?0:100.0*(baselineBytes-tierBytes)/baselineBytes;}
    }
    public static Result run(RecuerdoDao source,LongSupplier proof)throws IOException{
        long initial=stamp(proof);require(initial,proof);
        if(source==null)throw new IOException("Unavailable source");
        int total=source.contarTodos();require(initial,proof);
        LinkedHashSet<Integer> ids=new LinkedHashSet<>();
        List<CompactEpisodeArchive.Episode> episodes=new ArrayList<>();
        long remaining=MAX_CHARS;int skipped=0;long after=0;
        // Reserve a recent page and compare it with bounded keyset pages of older records.
        List<RecuerdoEntity> recent=source.recientes(PAGE);require(initial,proof);
        if(recent==null||recent.size()>PAGE)throw new IOException("Invalid snapshot");
        for(RecuerdoEntity r:recent){
            require(initial,proof);if(r==null||!ids.add(r.id))continue;
            long count=chars(r.frase)+chars(r.binario)+chars(r.etiquetas)+chars(r.emocion);
            if(r.id<=0||count>remaining){skipped++;continue;}remaining-=count;
            episodes.add(new CompactEpisodeArchive.Episode(r.id,r.timestamp,r.frase,r.emocion,r.intensidad,r.etiquetas,r.binario));
        }
        for(int page=0;page<MAX_SAMPLE/PAGE-1&&episodes.size()<MAX_SAMPLE&&remaining>0;page++){
            require(initial,proof);List<RecuerdoEntity> rows=source.pageForCloud(after,PAGE);require(initial,proof);
            if(rows==null||rows.size()>PAGE)throw new IOException("Invalid snapshot");
            if(rows.isEmpty())break;
            long last=after;
            for(RecuerdoEntity r:rows){
                require(initial,proof);if(r==null)continue;last=Math.max(last,r.id);if(!ids.add(r.id))continue;
                long count=chars(r.frase)+chars(r.binario)+chars(r.etiquetas)+chars(r.emocion);
                if(r.id<=0||count>remaining){skipped++;continue;}remaining-=count;
                episodes.add(new CompactEpisodeArchive.Episode(r.id,r.timestamp,r.frase,r.emocion,r.intensidad,r.etiquetas,r.binario));
            }
            if(last<=after||rows.size()<PAGE)break;after=last;
        }
        ids.clear();
        if(episodes.isEmpty())return new Result(total,0,skipped,0,0,0,0,0,0,0,0);
        LinkedHashSet<String> expressions=new LinkedHashSet<>();
        int sampled=episodes.size();long baselineBytes,tierBytes,jointBytes;int exact=0,comparisons=0,matching=0,jointExact=0,jointMatching=0;
        try(SQLiteDatabase baseline=SQLiteDatabase.create(null);
            CompactEpisodeArchive archive=CompactEpisodeArchive.forVolatileAudit();CompactJointArchive joint=new CompactJointArchive()){
            baseline.execSQL("CREATE TABLE recuerdos(id INTEGER PRIMARY KEY,timestamp INTEGER,frase TEXT,emocion TEXT,intensidad INTEGER,etiquetas TEXT,binario TEXT)");
            baseline.execSQL("CREATE VIRTUAL TABLE recuerdos_fts USING FTS4(frase, tokenize=unicode61,content=recuerdos)");
            baseline.beginTransaction();
            try{
                List<CompactEpisodeArchive.Episode> batch=new ArrayList<>();
                for(CompactEpisodeArchive.Episode e:episodes){
                    require(initial,proof);
                    baseline.execSQL("INSERT INTO recuerdos VALUES(?,?,?,?,?,?,?)",new Object[]{e.id,e.timestamp,e.frase,e.emocion,e.intensidad,e.etiquetas,e.binario});
                    batch.add(e);
                    if(batch.size()==32){archive.putBatch(batch);joint.putBatch(batch);batch.clear();}
                    if(expressions.size()<MAX_QUERIES&&e.frase!=null){
                        MemorySearchQuery q=MemorySearchQuery.contextual(e.frase);
                        if(!q.isEmpty()){
                            expressions.add(q.exactExpression());
                            for(List<String> group:q.groups())if(expressions.size()<MAX_QUERIES)expressions.add(MemorySearchQuery.expression(group));
                        }
                    }
                }
                if(!batch.isEmpty()){archive.putBatch(batch);joint.putBatch(batch);}
                baseline.execSQL("INSERT INTO recuerdos_fts(recuerdos_fts) VALUES('rebuild')");
                baseline.setTransactionSuccessful();
            }finally{baseline.endTransaction();}
            for(CompactEpisodeArchive.Episode e:episodes){require(initial,proof);if(equal(e,archive.get(e.id)))exact++;if(equal(e,joint.get(e.id)))jointExact++;}
            for(String query:expressions){
                for(boolean personal:new boolean[]{false,true})for(boolean oldest:new boolean[]{false,true}){
                    require(initial,proof);comparisons++;
                    List<Long> expected=baseline(baseline,query,personal,oldest);if(expected.equals(archive.search(query,personal,oldest,8)))matching++;if(expected.equals(joint.search(query,personal,oldest,8)))jointMatching++;
                }
            }
            require(initial,proof);archive.verifyIntegrity();joint.verifyIntegrity();
            baseline.execSQL("VACUUM");archive.compact();joint.compact();
            baselineBytes=scalar(baseline,"PRAGMA page_count")*scalar(baseline,"PRAGMA page_size");tierBytes=archive.allocatedBytes();jointBytes=joint.allocatedBytes();
            require(initial,proof);
        }finally{episodes.clear();expressions.clear();}
        require(initial,proof);
        return new Result(total,sampled,skipped,exact,comparisons,matching,baselineBytes,tierBytes,jointExact,jointMatching,jointBytes);
    }
    private static long chars(String s){return s==null?0:s.length();}
    private static long stamp(LongSupplier p){try{return p==null?0:p.getAsLong();}catch(RuntimeException e){return 0;}}
    private static void require(long initial,LongSupplier proof)throws IOException{if(initial<=0||stamp(proof)!=initial)throw new IOException("Owner authorization unavailable");}
    private static boolean equal(CompactEpisodeArchive.Episode a,CompactEpisodeArchive.Episode b){
        return b!=null&&a.id==b.id&&a.timestamp==b.timestamp&&a.intensidad==b.intensidad&&Objects.equals(a.frase,b.frase)&&Objects.equals(a.binario,b.binario)&&Objects.equals(a.emocion,b.emocion)&&Objects.equals(a.etiquetas,b.etiquetas);
    }
    private static long scalar(SQLiteDatabase db,String sql){try(Cursor c=db.rawQuery(sql,null)){if(!c.moveToFirst())throw new IllegalStateException();return c.getLong(0);}}
    private static List<Long> baseline(SQLiteDatabase db,String expression,boolean personal,boolean oldest){
        String order=oldest?"CASE WHEN timestamp>0 THEN 0 ELSE 1 END,timestamp ASC,id ASC":"timestamp DESC,id DESC";
        List<Long> result=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT r.id FROM recuerdos_fts JOIN recuerdos r ON r.id=recuerdos_fts.rowid WHERE recuerdos_fts MATCH ? AND (CAST(? AS INTEGER)=0 OR "+SHARED+") ORDER BY "+order+" LIMIT 8",new String[]{expression,personal?"1":"0"})){
            while(c.moveToNext())result.add(c.getLong(0));
        }return result;
    }
}
