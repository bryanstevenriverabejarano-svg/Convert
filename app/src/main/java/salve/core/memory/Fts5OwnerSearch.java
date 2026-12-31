package salve.core.memory;

import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteStatement;
import androidx.sqlite.driver.bundled.BundledSQLiteDriver;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import salve.data.db.MemoriaDatabase;
import salve.data.db.RecuerdoDao;
import salve.data.db.RecuerdoEntity;
import salve.data.db.RecuerdoLexicalRow;

/** Owner-verified FTS5 lexical route. Original Room remains authoritative.
 * Build one ephemeral index in the same Room transaction as lexical reads; no stale persistent index.
 * FTS4 remains an explicit fallback when the snapshot cannot complete or resources are unavailable. */
public final class Fts5OwnerSearch {
    static final int MAX_ROWS=20000,MAX_CHARS=8*1024*1024,PAGE=256;
    private static final String SHARED="(etiquetas IS NULL OR (instr(etiquetas, '\"manifiesto\"') = 0 AND instr(etiquetas, '\"identidad_creativa\"') = 0 AND instr(etiquetas, '\"investigacion_publica\"') = 0 AND instr(etiquetas, '\"fuentes_externas\"') = 0 AND instr(etiquetas, '\"sintesis_agente\"') = 0))";
    private Fts5OwnerSearch(){}
    @FunctionalInterface public interface Route {
        MemorySearchService.Result search(String input,MemorySearchQuery query,boolean personal,int limit,
                Map<String,Double> people,MemorySalience.When when,EpisodeOrigin episode,MemoryPractice.View practice,long now);
    }
    public static Route route(MemoriaDatabase db,BooleanSupplier owner,BooleanSupplier resources){
        return (input,query,personal,limit,people,when,episode,practice,now)->search(db,owner,resources,input,query,personal,limit,people,when,episode,practice,now);
    }
    private static MemorySearchService.Result unavailable(){
        return new MemorySearchService.Result(Collections.emptyList(),true,false);
    }
    private static boolean current(BooleanSupplier guard){try{return guard!=null&&guard.getAsBoolean();}catch(RuntimeException unavailable){return false;}}
    private static void require(BooleanSupplier guard){if(!current(guard))throw new IllegalStateException("Scope unavailable");}
    private static MemorySearchService.Result search(MemoriaDatabase db,BooleanSupplier owner,BooleanSupplier resources,
            String input,MemorySearchQuery query,boolean personal,int limit,Map<String,Double> people,
            MemorySalience.When when,EpisodeOrigin episode,MemoryPractice.View practice,long now){
        if(!current(owner))return unavailable();
        RecuerdoDao source=db.recuerdoDao();
        if(query!=null&&!query.isEmpty()&&current(resources)){
            try{
                MemorySearchService.Result result=db.runInTransaction(()->{
                    require(owner);require(resources);
                    try(Snapshot snapshot=new Snapshot(source,()->current(owner)&&current(resources))){
                        MemorySearchService.Result r=new MemorySearchService(source,snapshot::search).searchWithRecovery(
                                input,query,personal,limit,people,when,MemorySearchService.Strategy.CONTEXTUAL,episode,practice,now);
                        require(owner);
                        if(r.failed)return null;
                        android.util.Log.i("SalveFtsRoute","route=fts5 complete=true rows="+snapshot.rows+" index_reads="+r.indexReads);
                        return r;
                    }
                });
                if(result!=null&&current(owner))return result;
            }catch(RuntimeException|LinkageError unavailable){
                // No query, row text, identifiers or exception detail in diagnostics.
            }
        }
        if(!current(owner))return unavailable();
        android.util.Log.i("SalveFtsRoute","route=fts4 fallback=true");
        return new MemorySearchService(source).searchWithRecovery(input,query,personal,limit,people,when,
                MemorySearchService.Strategy.CONTEXTUAL,episode,practice,now);
    }
    static final class Snapshot implements AutoCloseable{
        private final RecuerdoDao source;
        private final BooleanSupplier guard;
        private final SQLiteConnection db;
        final int rows;
        Snapshot(RecuerdoDao source,BooleanSupplier guard){
            this.source=source;this.guard=guard;require(guard);
            int expected=source.contarTodos();if(expected<0||expected>MAX_ROWS)throw new IllegalStateException("Snapshot size");
            db=new BundledSQLiteDriver().open(":memory:");
            int count=0;long after=0,chars=0;
            try{
                exec("CREATE TABLE meta(id INTEGER PRIMARY KEY,timestamp INTEGER NOT NULL,etiquetas TEXT)");
                exec("CREATE VIRTUAL TABLE idx USING fts5(frase, tokenize=unicode61, content='',contentless_delete=1)");
                exec("BEGIN");
                while(count<expected){
                    require(guard);List<RecuerdoLexicalRow> page=source.pageForLexicalIndex(after,PAGE);
                    if(page==null||page.isEmpty()||page.size()>PAGE)throw new IllegalStateException("Incomplete snapshot");
                    try(SQLiteStatement m=db.prepare("INSERT INTO meta VALUES (?,?,?)");
                        SQLiteStatement x=db.prepare("INSERT INTO idx(rowid,frase) VALUES (?,?)")){
                        for(RecuerdoLexicalRow r:page){
                            if(r==null||r.id<=after||++count>expected)throw new IllegalStateException("Invalid snapshot row");
                            after=r.id;chars+=(r.frase==null?0:r.frase.length())+(r.etiquetas==null?0:r.etiquetas.length());
                            if(chars>MAX_CHARS)throw new IllegalStateException("Snapshot char bound");
                            m.bindLong(1,r.id);m.bindLong(2,r.timestamp);if(r.etiquetas==null)m.bindNull(3);else m.bindText(3,r.etiquetas);m.step();m.reset();
                            if(r.frase!=null){x.bindLong(1,r.id);x.bindText(2,r.frase);x.step();x.reset();}
                            if((count&63)==0)require(guard);
                        }
                    }
                }
                require(guard);if(count!=expected||source.contarTodos()!=expected)throw new IllegalStateException("Snapshot changed");
                exec("COMMIT");
            }catch(RuntimeException|Error failure){try{db.close();}catch(RuntimeException ignored){}throw failure;}
            rows=count;
        }
        List<RecuerdoEntity> search(String expression,boolean personal,int limit,boolean oldest){
            require(guard);
            if(expression==null||expression.isEmpty()||limit<=0||limit>256)throw new IllegalArgumentException("Invalid query");
            String order=oldest?"CASE WHEN timestamp > 0 THEN 0 ELSE 1 END,timestamp ASC,id ASC":"timestamp DESC,id DESC";
            List<Integer> ids=new ArrayList<>();
            try(SQLiteStatement q=db.prepare("SELECT m.id FROM idx JOIN meta m ON m.id=idx.rowid WHERE idx MATCH ? AND (?=0 OR "+SHARED+") ORDER BY "+order+" LIMIT ?")){
                q.bindText(1,expression);q.bindLong(2,personal?1:0);q.bindLong(3,limit);
                while(q.step())ids.add(q.getInt(0));
            }
            require(guard);if(ids.isEmpty())return Collections.emptyList();
            List<RecuerdoEntity> records=source.porIds(ids);
            if(records==null||records.size()!=ids.size())throw new IllegalStateException("Snapshot rows unavailable");
            Map<Integer,RecuerdoEntity> byId=new LinkedHashMap<>();
            for(RecuerdoEntity r:records)if(r!=null)byId.put(r.id,r);
            List<RecuerdoEntity> ordered=new ArrayList<>();
            for(Integer id:ids){RecuerdoEntity r=byId.get(id);if(r==null)throw new IllegalStateException("Missing row");ordered.add(r);}
            require(guard);return ordered;
        }
        private void exec(String sql){try(SQLiteStatement s=db.prepare(sql)){s.step();}}
        @Override public void close(){db.close();}
    }
}
