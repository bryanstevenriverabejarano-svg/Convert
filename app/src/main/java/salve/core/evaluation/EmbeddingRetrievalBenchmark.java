package salve.core.evaluation;

import java.util.*;
import java.util.function.BooleanSupplier;

/** Frozen, synthetic retrieval evaluation. No persistent index, memory, or generative inference. */
public final class EmbeddingRetrievalBenchmark {
    private EmbeddingRetrievalBenchmark() {}
    public static boolean isCommand(String input) {
        return input!=null && input.length()<=80 && (input.trim().equalsIgnoreCase("Comparar embeddings") || input.trim().equalsIgnoreCase("Comparar embeddings."));
    }
    public static boolean isNpuCommand(String input) {
        return input!=null && input.length()<=80 && (input.trim().equalsIgnoreCase("Comparar embeddings Qualcomm") || input.trim().equalsIgnoreCase("Comparar embeddings Qualcomm."));
    }
    public static boolean isGgufCommand(String input) {return input!=null&&input.length()<=80&&(input.trim().equalsIgnoreCase("Comparar embeddings GGUF")||input.trim().equalsIgnoreCase("Comparar embeddings GGUF."));}
    public static boolean isGgufProfileCommand(String input) {return input!=null&&input.length()<=80&&(input.trim().equalsIgnoreCase("Comparar embeddings GGUF perfil")||input.trim().equalsIgnoreCase("Comparar embeddings GGUF perfil."));}
    public interface Encoder {
        float[] query(String text) throws Exception;
        float[] passage(String text) throws Exception;
    }
    public static final List<String> CORPUS = Collections.unmodifiableList(Arrays.asList(
        "La bicicleta plegable tiene el cuadro granate.",
        "El coche de alquiler tiene la carroceria granate.",
        "El conejo blanco vive en una jaula de madera.",
        "El loro verde esta en una pajarera metalica.",
        "El faro del cabo Mistral se enciende al anochecer.",
        "La linterna del campamento tiene una bateria recargable.",
        "La mesa de trabajo de Mara es de roble.",
        "La silla de Mara es de pino.",
        "Etiqueta anterior del cajon: BETA. Fecha 12 de marzo.",
        "Correccion del 13 de marzo: la etiqueta definitiva del cajon es DELTA.",
        "En el experimento real la brujula queda al sur.",
        "En el cuento inventado la brujula queda al norte.",
        "Se entrego un cuaderno a Irene en la biblioteca.",
        "Se entrego un boligrafo a Alvaro en la cafeteria.",
        "La observacion del eclipse se hizo desde el puente.",
        "El astronomo guardo el telescopio en el armario."
    ));
    public static final class Query {
        public final String text; public final int expected;
        Query(String t,int e){text=t;expected=e;}
    }
    private static Query q(String text,int i){return new Query(text,i);}
    /** Calibration is distinct from the evaluation queries; no tuning with the held-out labels. */
    static final List<Query> CALIBRATION = Collections.unmodifiableList(Arrays.asList(
        q("Que material tiene la mesa de Mara?",6),q("What colour is the rental car?",1),
        q("Donde se guardo el aparato de observacion astronomica?",15),
        q("Que precio tenia el billete de tren?",-1),q("Como se prepara el gazpacho?",-1),q("Cual es la clave de la caja fuerte?",-1)));
    public static final List<Query> EVALUATION = Collections.unmodifiableList(Arrays.asList(
        q("De que color era el vehiculo de dos ruedas?",0),q("Which animal was kept in a wooden cage?",2),
        q("Que pajaro tenia una vivienda de metal?",3),q("When does the beacon at Cape Mistral turn on?",4),
        q("Que aparato ilumina el campamento y se puede recargar?",5),q("De que madera es el asiento de Mara?",7),
        q("Que identificador del cajon quedo corregido el dia 13?",9),q("Que sentido marco la brujula en el ensayo real, no el relato?",10),
        q("Que direccion aparecia en el relato ficticio?",11),q("What did Irene receive at the library?",12),
        q("Quien recibio el instrumento para escribir en la cafeteria?",13),q("Desde donde se vio el fenomeno solar?",14),
        q("Que numero de telefono tenia Irene?",-1),q("Cuanto costo el telescopio?",-1),
        q("Que tipo de pan compro Mara?",-1),q("Who won the chess match?",-1)));
    public static final class Score {
        public final int top,rank; public final double best;
        Score(int top,int rank,double best){this.top=top;this.rank=rank;this.best=best;}
    }
    static double cosine(float[] a,float[] b) {
        if(a==null||b==null||a.length!=b.length||a.length==0||a.length>2048)throw new IllegalArgumentException("Incompatible vector");
        double dot=0,aa=0,bb=0;
        for(int i=0;i<a.length;i++){
            if(!Float.isFinite(a[i])||!Float.isFinite(b[i]))throw new IllegalArgumentException("Nonfinite vector");
            dot+=(double)a[i]*b[i];aa+=(double)a[i]*a[i];bb+=(double)b[i]*b[i];
        }
        if(aa<=1e-12||bb<=1e-12)throw new IllegalArgumentException("Empty vector");
        return Math.max(-1,Math.min(1,dot/Math.sqrt(aa*bb)));
    }
    static Score rank(float[] query,List<float[]> docs,int expected){
        List<Integer> ids=new ArrayList<>();double[] scores=new double[docs.size()];
        for(int i=0;i<docs.size();i++){scores[i]=cosine(query,docs.get(i));ids.add(i);}
        ids.sort((a,b)->{int cmp=Double.compare(scores[b],scores[a]);return cmp==0?Integer.compare(a,b):cmp;});
        return new Score(ids.get(0),expected<0?0:ids.indexOf(expected)+1,scores[ids.get(0)]);
    }
    /** Threshold determined on six calibration queries only. Ties prefer abstention. */
    static double calibrate(List<Score> scores,List<Query> queries){
        if(scores.size()!=queries.size()||scores.isEmpty())throw new IllegalArgumentException("Calibration input");
        TreeSet<Double> candidates=new TreeSet<>();candidates.add(-1.0);candidates.add(Math.nextUp(1.0));
        for(Score s:scores){candidates.add(s.best);candidates.add(Math.nextUp(s.best));}
        int best=-1;double threshold=0;
        for(double t:candidates){int hits=0;for(int i=0;i<scores.size();i++){
            Score s=scores.get(i);Query q=queries.get(i);
            if(q.expected<0?s.best<t:s.best>=t&&s.top==q.expected)hits++;
        }if(hits>=best){best=hits;threshold=t;}}
        return threshold;
    }
    public static final class Report {
        public final int positives, negatives, top1, acceptedCorrect, abstentions, falseAccepts;
        public final double mrr, threshold; public final long encodingMs;
        public final List<String> rows;
        Report(int p,int n,int t,int a,int ab,int fa,double m,double th,long ms,List<String> r){
            positives=p;negatives=n;top1=t;acceptedCorrect=a;abstentions=ab;falseAccepts=fa;mrr=m;threshold=th;encodingMs=ms;rows=Collections.unmodifiableList(new ArrayList<>(r));
        }
        public String summary(){return "Top-1: "+top1+"/"+positives+"; MRR: "+String.format(Locale.ROOT,"%.3f",mrr)+
            "; positivas aceptadas correctas: "+acceptedCorrect+"/"+positives+"; negativas rechazadas: "+abstentions+"/"+negatives+
            "; aceptaciones falsas: "+falseAccepts+"; ms corpus+consultas: "+encodingMs+"; umbral propio: "+String.format(Locale.ROOT,"%.4f",threshold);}
    }
    static void guard(BooleanSupplier stop) throws InterruptedException {if(stop.getAsBoolean())throw new InterruptedException("Benchmark detenido");}
    public static Report run(Encoder encoder,BooleanSupplier stop)throws Exception{
        Objects.requireNonNull(encoder);Objects.requireNonNull(stop);
        long started=System.nanoTime();List<float[]> docs=new ArrayList<>();
        for(String text:CORPUS){guard(stop);float[] v=encoder.passage(text);guard(stop);cosine(v,v);docs.add(v.clone());}
        List<Score> calibration=new ArrayList<>();for(Query q:CALIBRATION){guard(stop);calibration.add(rank(encoder.query(q.text),docs,q.expected));guard(stop);}
        double threshold=calibrate(calibration,CALIBRATION);
        int p=0,n=0,t=0,a=0,ab=0,fa=0;double rr=0;List<String> rows=new ArrayList<>();
        for(Query q:EVALUATION){guard(stop);Score s=rank(encoder.query(q.text),docs,q.expected);guard(stop);boolean accept=s.best>=threshold;
            if(q.expected<0){n++;if(accept)fa++;else ab++;}else{p++;if(s.top==q.expected){t++;if(accept)a++;}rr+=1.0/s.rank;}
            rows.add("Q"+(rows.size()+1)+": esperado="+q.expected+", top="+s.top+", rank="+s.rank+", acepta="+accept);}
        return new Report(p,n,t,a,ab,fa,rr/p,threshold,(System.nanoTime()-started)/1_000_000L,rows);
    }
}
