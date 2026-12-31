package salve.data.db;

import org.junit.Test;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.runner.RunWith;
import java.nio.file.Files;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import salve.data.db.CompactEpisodeArchive;
import salve.data.db.CompactEpisodeArchive.Episode;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
@RunWith(AndroidJUnit4.class)
public class CompactArchiveGalaxyTest {
 static final String SHARED="(etiquetas IS NULL OR (instr(etiquetas, '\"manifiesto\"') = 0 AND instr(etiquetas, '\"identidad_creativa\"') = 0 AND instr(etiquetas, '\"investigacion_publica\"') = 0 AND instr(etiquetas, '\"fuentes_externas\"') = 0 AND instr(etiquetas, '\"sintesis_agente\"') = 0))";
 static void check(boolean ok,String name){if(!ok)throw new IllegalStateException(name);}
 static List<Long> baseline(SQLiteDatabase db,String expression,boolean personal,boolean oldest){
  String order=oldest?"CASE WHEN timestamp>0 THEN 0 ELSE 1 END,timestamp ASC,id ASC":"timestamp DESC,id DESC";
  List<Long> a=new ArrayList<>(); try(Cursor c=db.rawQuery("SELECT r.id FROM recuerdos_fts JOIN recuerdos r ON r.id=recuerdos_fts.rowid WHERE recuerdos_fts MATCH ? AND (CAST(? AS INTEGER)=0 OR "+SHARED+") ORDER BY "+order+" LIMIT 8",new String[]{expression,personal?"1":"0"})){
   while(c.moveToNext())a.add(c.getLong(0));}return a;
 }
 static void equal(Episode a,Episode b){check(b!=null&&a.id==b.id&&a.timestamp==b.timestamp&&a.intensidad==b.intensidad&&Objects.equals(a.frase,b.frase)&&Objects.equals(a.emocion,b.emocion)&&Objects.equals(a.etiquetas,b.etiquetas)&&Objects.equals(a.binario,b.binario),"roundtrip "+a.id);}
 @Test public void syntheticRoundTripsAndQueryParity()throws Exception{
  File directory=Files.createTempDirectory(InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir().toPath(),"salve-compact-test-").toFile();
  String BASE=new File(directory,"baseline.sqlite").getAbsolutePath();
  File tierFile=new File(directory,"experimental-compact-test.sqlite");
  String TIER=tierFile.getAbsolutePath();
  try {
  String[] topics={"café","música","dibujo","recuerdo","niñez","Babel","ciencia","matemática","árbol","biblioteca","azul","verde"};
  String[] tags={null,"[\"memoria_manual\"]","[\"manifiesto\"]","[\"identidad_creativa\"]","[\"investigacion_publica\"]","[\"fuentes_externas\"]","[\"sintesis_agente\"]","[\"memoria_auto\",\"pcloud\"]"};
  Random rng=new Random(652);List<Episode> episodes=new ArrayList<>();
  try(SQLiteDatabase base=SQLiteDatabase.openOrCreateDatabase(BASE,null);CompactEpisodeArchive tier=new CompactEpisodeArchive(tierFile)){
   base.execSQL("CREATE TABLE recuerdos(id INTEGER PRIMARY KEY,timestamp INTEGER,frase TEXT,emocion TEXT,intensidad INTEGER,etiquetas TEXT,binario TEXT)");
   base.execSQL("CREATE VIRTUAL TABLE recuerdos_fts USING FTS4(frase, tokenize=unicode61,content=recuerdos)");
   base.beginTransaction();List<Episode> batch=new ArrayList<>();
   try{
    for(int i=1;i<=180;i++){
      String topic=topics[rng.nextInt(topics.length)],other=topics[rng.nextInt(topics.length)];
      String frase="episodio"+i+" "+topic+" "+other+" El recuerdo de una tarde en un laboratorio. La biblioteca guardaba textos y fotografías, y escuchamos una canción. Aprendimos a distinguir conocimientos y experiencias, observamos un fenómeno sencillo y comparamos sus detalles. "+(i%12==0?"🐉 emoji y café":"");
      if(i%53==0)frase=null;
      String binary=i%7==0?null:"01010010 01100101 01100011 01110101 01100101 01110010 01100100 01101111 "+i;
      Episode e=new Episode(i,i%19==0?0:100000+i/3,frase,i%5==0?null:"curiosidad",i%10,tags[i%tags.length],binary);episodes.add(e);
      base.execSQL("INSERT INTO recuerdos VALUES(?,?,?,?,?,?,?)",new Object[]{e.id,e.timestamp,e.frase,e.emocion,e.intensidad,e.etiquetas,e.binario});batch.add(e);if(batch.size()==100){tier.putBatch(batch);batch.clear();}
    }
    if(!batch.isEmpty())tier.putBatch(batch);System.out.println("INSERTED="+episodes.size());base.execSQL("INSERT INTO recuerdos_fts(recuerdos_fts) VALUES('rebuild')");base.setTransactionSuccessful();
   }finally{base.endTransaction();}
   for(Episode e:episodes)equal(e,tier.get(e.id));System.out.println("ROUNDTRIP_DONE");
   int pass=0;int legacyAndDifferences=0;long sumBase=0,sumNew=0;
   for(int i=0;i<36;i++){
    String query=i%3==0?"\"episodio"+(1+rng.nextInt(180))+"\"":i%3==1?"\""+topics[rng.nextInt(topics.length)]+"\" OR \""+topics[rng.nextInt(topics.length)]+"\"":"\"inexistente"+i+"\"";
    boolean personal=i%2==0,oldest=i%4==0;
    long s=System.nanoTime();List<Long> a=baseline(base,query,personal,oldest);sumBase+=System.nanoTime()-s;
    s=System.nanoTime();List<Long>b=tier.search(query,personal,oldest,8);sumNew+=System.nanoTime()-s;
    check(a.equals(b),"parity test "+i+" baseline="+a+" tier="+b);pass++;if(pass%10==0)System.out.println("PARITY_SO_FAR="+pass);
   }
   for(String q:new String[]{"\"cafe\"","\"biblioteca\" AND \"cafe\"","\"una tarde\"","\"niñez\"","\"árbol\"","\"Babel\""}){
    for(boolean p:new boolean[]{false,true})for(boolean o:new boolean[]{false,true}){List<Long> oldHits=baseline(base,q.replace(" AND "," "),p,o), newHits=tier.search(q,p,o,8);check(oldHits.equals(newHits),"semantic parity: "+q+" personal="+p+" oldest="+o+" baseline="+oldHits+" tier="+newHits);if(q.contains(" AND ")&&!baseline(base,q,p,o).equals(oldHits))legacyAndDifferences++;pass++;if(pass%10==0)System.out.println("PARITY_SO_FAR="+pass);}
   }
   Episode old=episodes.get(134);tier.delete(old.id);check(tier.get(old.id)==null,"delete");
   check(tier.search("\"episodio135\"",false,false,8).isEmpty(),"delete index");
   Episode update=new Episode(old.id,987654,"nueva actualización café",null,5,"[\"memoria_manual\"]","binario");tier.put(update);equal(update,tier.get(old.id));check(tier.search("\"actualización\"",false,false,8).contains(old.id),"update search");
   tier.put(old);equal(old,tier.get(old.id));try{tier.putBatch(java.util.Arrays.asList(new Episode(old.id,0,"should roll back",null,0,null,null),new Episode(99999,0,"\uD800",null,0,null,null)));throw new IllegalStateException("accepted malformed UTF16");}catch(java.io.IOException expected){}equal(old,tier.get(old.id));check(tier.get(99999)==null,"batch rollback");tier.verifyIntegrity();
   base.execSQL("VACUUM");tier.compact();
   android.util.Log.i("SalveCompactArchiveTest","ROUNDTRIPS="+episodes.size()+" PARITY="+pass+" LEGACY_EXPLICIT_AND_DIFFERENCES="+legacyAndDifferences+" MUTATION_ROLLBACK_INTEGRITY=PASS BASELINE_MEAN_MS="+(sumBase/36.0/1e6)+" TIER_MEAN_MS="+(sumNew/36.0/1e6));
  }
  long b=new File(BASE).length(),t=new File(TIER).length();
  android.util.Log.i("SalveCompactArchiveTest","BASELINE_BYTES="+b+" TIER_BYTES="+t+" SAVING_PCT="+(100.0*(b-t)/b));
  System.out.println("GALAXY_COMPACT_ARCHIVE=PASS");
  } finally {File[] children=directory.listFiles();if(children!=null)for(File file:children)Files.deleteIfExists(file.toPath());Files.deleteIfExists(directory.toPath());}
 }
}