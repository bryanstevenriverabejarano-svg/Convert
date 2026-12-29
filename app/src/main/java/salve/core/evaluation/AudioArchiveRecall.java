package salve.core.evaluation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import salve.core.memory.EpisodeOrigin;
import salve.core.visual.VisualSemanticRecall;

/** Fixed diagnostic cohort of ordinary written episodes from earlier synthetic conversations.
 * These specifications identify candidates; missing archive sources are never fabricated. */
public final class AudioArchiveRecall {
    private AudioArchiveRecall() {}
    public static final int COUNT=6;
    private static final String[] EXPECTED={
        "Ahora corrijo el ejemplo de Qelvar: eran seis canicas blancas, no cinco.",
        "Y en otro ejemplo ficticio, el taller Zunera tiene dos canicas violetas dentro de una caja de vidrio.",
        "En un ejemplo ficticio, la biblioteca Velun tiene ocho fichas amarillas dentro de un cofre de madera.",
        "En otra biblioteca ficticia, Neral tiene tres fichas verdes en una caja de carton.",
        "En un ejemplo ficticio, el museo Terval tiene siete monedas azules en una urna de vidrio.",
        "En otro museo ficticio, Lurien tiene cuatro monedas blancas en una bolsa de tela."
    };
    private static final long[] DISPATCH={1798574225370L,1798574010965L,1798576850087L,1798576884993L,1798578383199L,1798578417068L};
    private static final String[] SHA={
        "1d9eee98fd6fbf63cec324548606da557d253997ecb000a49df760368f01179d",
        "1a6bad4398775d29715af708fd0ad011e11e9eb9e4180fc2f1b513d697d6ee30",
        "bfcb0af80c29dca5e955d51509f596934c5a673e04ff241d440decfb680d695b",
        "d1eca5237e69e19688fc7ed74d35fc3f122f696426885cbab96348dc8459b0de",
        "babcf40ec89d230e0142a758bab00d6aebcc6163d840d11d9f7e78dcdf618ef0",
        "25a16366686becd85d905434e1ea63df8bb5e2434101dfdefa981102423c8c88"
    };
    private static final long[] BYTES={115156L,114872L,117056L,99480L,110860L,104664L};
    public static final long WINDOW_MS=15000L;
    public static String expected(int i){return EXPECTED[i];}
    public static long dispatched(int i){return DISPATCH[i];}
    public static String sha(int i){return SHA[i];}
    public static long bytes(int i){return BYTES[i];}
    public static String filename(int i){return String.format(Locale.ROOT,"audio%02d.wav",i+1);}
    public static boolean isCommand(String s){return s!=null&&s.trim().equalsIgnoreCase("Busca en mis recuerdos de audio: prueba del archivo local");}
    public static final class Entry {
        public final long id,at;
        public final int tries;
        public final String payload;
        public Entry(long id,long at,int tries,String payload){this.id=id;this.at=at;this.tries=tries;this.payload=payload;}
    }
    public static final class Source {
        public final long row;
        public final String episode,text;
        public final boolean synced;
        Source(long row,String episode,String text,boolean synced){this.row=row;this.episode=episode;this.text=text;this.synced=synced;}
    }
    public static Source select(int i,List<Entry> candidates){
        if(i<0||i>=COUNT||candidates==null||candidates.size()>16)return null;
        Source selected=null;
        for(Entry entry:candidates){
            if(entry==null||entry.id<=0||entry.at<DISPATCH[i]-WINDOW_MS||entry.at>DISPATCH[i]+WINDOW_MS
                    ||entry.payload==null||entry.payload.length()>8192)continue;
            try{
                JsonObject event=JsonParser.parseString(entry.payload).getAsJsonObject();
                EpisodeOrigin origin=EpisodeOrigin.fromRawEvent(event);
                if(origin==null||!origin.matchesInput(false)||!event.has("content")||!event.get("content").isJsonPrimitive()
                        ||!event.get("content").getAsJsonPrimitive().isString())continue;
                String text=event.get("content").getAsString();
                if(!EXPECTED[i].equals(text))continue;
                long time=event.get("time_ms").getAsLong();
                if(time<DISPATCH[i]-WINDOW_MS||time>DISPATCH[i]+WINDOW_MS)continue;
                if(selected!=null)return null; // ambiguous prior episode; no fabricated result
                selected=new Source(entry.id,origin.id(),text,entry.tries==-1);
            }catch(RuntimeException malformed){ /* no record */ }
        }
        return selected;
    }
    public static boolean complete(Source[] sources){
        if(sources==null||sources.length!=COUNT)return false;
        Set<Long> rows=new HashSet<>();Set<String> episodes=new HashSet<>();
        for(int i=0;i<COUNT;i++){Source s=sources[i];if(s==null||!EXPECTED[i].equals(s.text)||!rows.add(s.row)||!episodes.add(s.episode))return false;}
        return true;
    }
    public interface Encoder {float[] text(String s)throws Exception;float[] audio(int i)throws Exception;}
    public static final class Result {
        public final int top1;
        public final double minMargin;
        Result(int top1,double minMargin){this.top1=top1;this.minMargin=minMargin;}
    }
    public static Result compare(String[] actual,Encoder encoder,BooleanSupplier stop)throws Exception{
        if(actual==null||actual.length!=COUNT)throw new IllegalArgumentException("missing archive candidates");
        for(int i=0;i<COUNT;i++)if(!EXPECTED[i].equals(actual[i]))throw new IllegalArgumentException("unexpected source");
        float[][] docs=new float[COUNT][];
        for(int i=0;i<COUNT;i++){
            if(stop.getAsBoolean())throw new InterruptedException();
            docs[i]=encoder.text("title: none | text: "+actual[i]);
        }
        int correct=0;double minMargin=Double.POSITIVE_INFINITY;
        for(int i=0;i<COUNT;i++){
            if(stop.getAsBoolean())throw new InterruptedException();
            float[] q=encoder.audio(i);double first=-Double.MAX_VALUE,second=-Double.MAX_VALUE;int best=-1;
            for(int j=0;j<COUNT;j++){
                double score=VisualSemanticRecall.similarity(q,docs[j]);
                if(score>first){second=first;first=score;best=j;}else if(score>second)second=score;
            }
            double margin=first-second;minMargin=Math.min(minMargin,margin);
            if(best==i&&margin>1e-6)correct++;
        }
        if(stop.getAsBoolean())throw new InterruptedException();
        return new Result(correct,minMargin);
    }
}
