package salve.data.db;

import android.app.Application;
import android.content.Context;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Android Room regression: only synthetic data and a dedicated local test database. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28,application=Application.class)
public class StorageAudit07Test {
    private Context context;private MemoriaDatabase db;
    @Before public void open(){context=RuntimeEnvironment.getApplication();context.deleteDatabase("audit07-db-test");db=MemoriaDatabase.builder(context,"audit07-db-test").allowMainThreadQueries().build();}
    @After public void close(){if(db!=null)db.close();context.deleteDatabase("audit07-db-test");}

    @Test public void stableNodeIdKeepsOtherEdgesOnDuplicateOrUpdate(){
        KnowledgeNodeEntity a=new KnowledgeNodeEntity();a.etiqueta="A";
        KnowledgeNodeEntity b=new KnowledgeNodeEntity();b.etiqueta="B";
        a.id=db.knowledgeNodeDao().insert(a);b.id=db.knowledgeNodeDao().insert(b);
        KnowledgeRelationEntity edge=new KnowledgeRelationEntity();edge.origenId=a.id;edge.destinoId=b.id;edge.tipoRelacion="relacion";edge.peso=.5;
        long id=db.knowledgeRelationDao().insert(edge);
        KnowledgeNodeEntity duplicate=new KnowledgeNodeEntity();duplicate.etiqueta="A";
        assertThrows(RuntimeException.class,()->db.knowledgeNodeDao().insert(duplicate));
        a.resumen="Nuevo resumen";db.knowledgeNodeDao().update(a);
        assertEquals(a.id,db.knowledgeNodeDao().findByEtiqueta("A").id);
        assertEquals(id,db.knowledgeRelationDao().relacionesDesde(a.id,4).get(0).id);
        edge.peso=Double.NaN;assertThrows(IllegalArgumentException.class,()->db.knowledgeRelationDao().insert(edge));
    }

    private RecuerdoEntity row(String text,String tags){
        RecuerdoEntity r=new RecuerdoEntity();r.frase=text;r.etiquetas=tags;r.timestamp=123;r.emocion="neutral";r.intensidad=5;return r;
    }

    @Test public void literalPatternsAndProfileBoundariesDoNotMatchArbitraryTags(){
        db.recuerdoDao().insertRecuerdo(row("100%","[\"profile:name\"]"));
        db.recuerdoDao().insertRecuerdo(row("otro asunto","[\"not_profile:name\"]"));
        db.recuerdoDao().insertRecuerdo(row("literal_","[\"frase \\\"profile:name\\\"\"]"));
        assertEquals(1,db.recuerdoDao().filtrarRecuerdos("%").size());
        assertEquals(1,db.recuerdoDao().filtrarRecuerdos("_").size());
        assertTrue(db.recuerdoDao().filtrarRecuerdos("").isEmpty());
        assertEquals(1,db.recuerdoDao().perfiles().size());
        assertEquals(1,db.recuerdoDao().eliminarPorEtiqueta("profile:name"));
        assertEquals(2,db.recuerdoDao().contarTodos());
    }

    @Test public void escapedExactTagIsParsedAndFalsePositiveIsNotDeleted(){
        db.recuerdoDao().insertRecuerdo(row("exacto","[\"profile:\\u006eame\"]"));
        db.recuerdoDao().insertRecuerdo(row("cita","[\"profile:name_extra\"]"));
        assertEquals("exacto",db.recuerdoDao().ultimoPorEtiqueta("profile:name").frase);
        assertEquals(1,db.recuerdoDao().eliminarPorEtiqueta("profile:name"));
        assertEquals(1,db.recuerdoDao().contarTodos());
    }

    @Test public void latestExactTagAcrossPagesPreservesMalformedAndNeighbours(){
        RecuerdoDao dao=db.recuerdoDao();
        db.runInTransaction(()->{
            RecuerdoEntity first=row("anterior","[\"profile:preference_cafe\"]");first.timestamp=100;dao.insertRecuerdo(first);
            for(int i=0;i<130;i++)dao.insertRecuerdo(row("cita "+i,"[\"dijo \\\"profile:preference_cafe\\\"\"]"));
            RecuerdoEntity neighbour=row("vecino","[\"profile:preference_cafeteria\"]");neighbour.timestamp=999;dao.insertRecuerdo(neighbour);
            RecuerdoEntity malformed=row("roto","[\"profile:preference_cafe\",");malformed.timestamp=999;dao.insertRecuerdo(malformed);
            RecuerdoEntity newest=row("vigente","[\"profile:preference_\\u0063afe\"]");newest.timestamp=200;dao.insertRecuerdo(newest);
        });
        assertEquals("vigente",dao.ultimoPorEtiqueta("profile:preference_cafe").frase);
        assertEquals(2,dao.eliminarPorEtiqueta("profile:preference_cafe"));
        assertEquals(132,dao.contarTodos());
    }

    @Test public void sharedChronologyAndFtsExcludeEscapedPrivateAndMalformedTags(){
        db.recuerdoDao().insertRecuerdo(row("sintetico privado","[\"investigacion_pu\\u0062lica\"]"));
        db.recuerdoDao().insertRecuerdo(row("sintetico normal","[\"not_investigacion_publica\"]"));
        db.recuerdoDao().insertRecuerdo(row("sintetico restante","[malformed]"));
        assertEquals("sintetico normal",db.recuerdoDao().primerRecuerdoCompartido().frase);
        assertEquals("sintetico normal",db.recuerdoDao().ultimoRecuerdoCompartido().frase);
        assertEquals(1,db.recuerdoDao().buscarIndice("sintetico",true,10).size());
        assertEquals(3,db.recuerdoDao().buscarIndice("sintetico",false,10).size());
    }

    @Test public void samePluginIdentityCannotBeReplacedByAnotherPath(){
        PluginDao plugins=db.pluginDao();
        long first=plugins.insertPlugin(new PluginEntity("sintético","1","metadata_a",.3,1));
        assertEquals(first,plugins.insertPlugin(new PluginEntity("sintético","1","metadata_a",.8,2)));
        assertThrows(IllegalStateException.class,()->plugins.insertPlugin(new PluginEntity("sintético","1","metadata_b",1,3)));
        long second=plugins.insertPlugin(new PluginEntity("sintético","2","metadata_b",.3,4));
        assertNotEquals(first,second);
        assertThrows(IllegalStateException.class,()->plugins.deletePlugin("sintético"));
        assertEquals(2,plugins.getAllPlugins().size());
        assertEquals(1,plugins.deletePluginById((int)first));
        assertEquals(1,plugins.getAllPlugins().size());
    }

    @Test public void oversizedSearchFailsExplicitlyButDoesNotDeleteAnything(){
        db.runInTransaction(()->{for(int i=0;i<501;i++)db.recuerdoDao().insertRecuerdo(row("sintético "+i,"[]"));});
        assertThrows(IllegalStateException.class,()->db.recuerdoDao().filtrarRecuerdos("sintético"));
        assertEquals(501,db.recuerdoDao().contarTodos());
        assertEquals(501,db.recuerdoDao().todosLosIds().size());
    }
}
