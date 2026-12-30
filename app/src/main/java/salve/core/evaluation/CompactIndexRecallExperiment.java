package salve.core.evaluation;

import java.util.*;
import java.util.function.BooleanSupplier;

/** Synthetic-only comparison of exact and conservatively bounded INT8 top-2 retrieval. */
public final class CompactIndexRecallExperiment {
    private CompactIndexRecallExperiment(){}
    static final int DIM=768;
    static final double EPS=2e-6;
    public static boolean isCommand(String input){return input!=null&&input.length()<=80&&("Comparar indice compacto GGUF".equalsIgnoreCase(input.trim())||"Comparar indice compacto GGUF.".equalsIgnoreCase(input.trim()));}
    static final class Entry {
        final int id; final byte[] quant; final float inverseNorm,error;
        Entry(int id,float[] v){this.id=id;quant=new byte[DIM];float max=0;for(float x:v)max=Math.max(max,Math.abs(x));long sum=0;for(int i=0;i<DIM;i++){quant[i]=(byte)Math.round(v[i]*127f/max);sum+=(long)quant[i]*quant[i];}if(sum<=0)throw new IllegalArgumentException("Empty quantization");inverseNorm=(float)(1/Math.sqrt(sum));double residual=0;for(int i=0;i<DIM;i++){double d=v[i]-(double)quant[i]*inverseNorm;residual+=d*d;}error=Math.nextUp((float)(Math.sqrt(residual)+1e-6));}
        double approximate(float[] q){double s=0;for(int i=0;i<DIM;i++)s+=(double)q[i]*quant[i];return s*inverseNorm;}
    }
    static float[] normalize(float[] v){if(v==null||v.length!=DIM)throw new IllegalArgumentException("Dimension incompatible");double sum=0;for(float x:v){if(!Float.isFinite(x))throw new IllegalArgumentException("Invalid vector");sum+=(double)x*x;}if(!(sum>0)||!Double.isFinite(sum))throw new IllegalArgumentException("Empty vector");float[] out=new float[DIM];double norm=Math.sqrt(sum);for(int i=0;i<DIM;i++)out[i]=(float)(v[i]/norm);return out;}
    static double dot(float[] a,float[] b){double s=0;for(int i=0;i<DIM;i++)s+=(double)a[i]*b[i];return s;}
    static final class Hit {final int id;final double score;Hit(int id,double score){this.id=id;this.score=score;}}
    static final Comparator<Hit> ORDER=Comparator.comparingDouble((Hit h)->h.score).reversed().thenComparingInt(h->h.id);
    static final class Ranked {final List<Hit> hits;final int candidates;Ranked(List<Hit> h,int c){hits=h;candidates=c;}}
    static void guard(BooleanSupplier stop)throws InterruptedException{if(stop.getAsBoolean())throw new InterruptedException("Cancelled compact experiment");}
    static Ranked full(float[] q,List<float[]> docs,BooleanSupplier stop)throws InterruptedException{List<Hit> hits=new ArrayList<>();for(int i=0;i<docs.size();i++){if((i&15)==0)guard(stop);hits.add(new Hit(i,dot(q,docs.get(i))));}hits.sort(ORDER);return new Ranked(new ArrayList<>(hits.subList(0,2)),docs.size());}
    static Ranked compact(float[] q,List<Entry> entries,List<float[]> exact,BooleanSupplier stop)throws InterruptedException{
        if(entries.size()<2||entries.size()!=exact.size())throw new IllegalArgumentException("Corpus mismatch");double norm=Math.sqrt(dot(q,q));PriorityQueue<Double> lower=new PriorityQueue<>();
        for(Entry e:entries){if((e.id&15)==0)guard(stop);double bound=e.approximate(q)-norm*e.error-EPS;if(lower.size()<2)lower.add(bound);else if(bound>lower.peek()){lower.poll();lower.add(bound);}}
        double boundary=lower.peek();List<Hit> hits=new ArrayList<>();for(Entry e:entries){if((e.id&15)==0)guard(stop);if(e.approximate(q)+norm*e.error+EPS>=boundary)hits.add(new Hit(e.id,dot(q,exact.get(e.id))));}
        hits.sort(ORDER);if(hits.size()<2)throw new IllegalStateException("Incomplete bound");return new Ranked(new ArrayList<>(hits.subList(0,2)),hits.size());
    }
    static boolean same(Ranked a,Ranked b){return a.hits.size()==2&&b.hits.size()==2&&a.hits.get(0).id==b.hits.get(0).id&&a.hits.get(1).id==b.hits.get(1).id&&Double.compare(a.hits.get(0).score,b.hits.get(0).score)==0&&Double.compare(a.hits.get(1).score,b.hits.get(1).score)==0;}
    static List<String> corpus(){List<String> docs=new ArrayList<>(EmbeddingRetrievalBenchmark.CORPUS);String[] objects={"vitral","reloj","mapa","campana","maceta","cuenco","espejo","puerta","cuchara","lampara","estuche","cortina"};String[] places={"estacion","taller","museo","mirador"};for(int i=0;i<objects.length;i++)for(int j=0;j<places.length;j++)docs.add("Registro sintetico "+i+"-"+j+": el objeto "+objects[i]+" esta en "+places[j]+", etiqueta Z"+(100+i*4+j)+".");return docs;}
    public static final class Report {
        public final int documents,queries,exactMatches,positiveCorrect,positives,meanCandidatesMilli,maxCandidates;public final long fullBytes,compactBytes,encodeMs,fullMicros,compactMicros;
        Report(int d,int q,int m,int pc,int p,int c,int max,long ms,long f,long t){documents=d;queries=q;exactMatches=m;positiveCorrect=pc;positives=p;meanCandidatesMilli=c*1000/q;maxCandidates=max;fullBytes=(long)d*DIM*4;compactBytes=(long)d*(DIM+8);encodeMs=ms;fullMicros=f;compactMicros=t;}
        public String summary(){return "Indice compacto GGUF sintetico: top-2 exactos "+exactMatches+"/"+queries+", positivos top-1 del modelo "+positiveCorrect+"/"+positives+", corpus "+documents+". Bytes de vectores "+fullBytes+" -> "+compactBytes+"; candidatos exactos medios "+String.format(Locale.ROOT,"%.3f",meanCandidatesMilli/1000.0)+", max "+maxCandidates+". Codificacion ms "+encodeMs+"; comparacion total de consultas en microsegundos exacta/compacta "+fullMicros+"/"+compactMicros+". Los vectores exactos se conservan solo durante este ensayo; no es una medicion de RAM real ni de recuperacion de recuerdos.";}
    }
    public static Report run(EmbeddingRetrievalBenchmark.Encoder encoder,BooleanSupplier stop)throws Exception{
        Objects.requireNonNull(encoder);Objects.requireNonNull(stop);List<float[]> docs=new ArrayList<>();List<Entry> entries=new ArrayList<>();long encodeNs=0,fullNs=0,compactNs=0;int matches=0,correct=0,positives=0,candidates=0,max=0,qCount=0;
        for(String text:corpus()){guard(stop);long t=System.nanoTime();float[] v=normalize(encoder.passage(text));encodeNs+=System.nanoTime()-t;guard(stop);entries.add(new Entry(docs.size(),v));docs.add(v);}
        for(EmbeddingRetrievalBenchmark.Query query:EmbeddingRetrievalBenchmark.EVALUATION){guard(stop);long t=System.nanoTime();float[] q=normalize(encoder.query(query.text));encodeNs+=System.nanoTime()-t;guard(stop);Ranked a,b;if((qCount&1)==0){t=System.nanoTime();a=full(q,docs,stop);fullNs+=System.nanoTime()-t;t=System.nanoTime();b=compact(q,entries,docs,stop);compactNs+=System.nanoTime()-t;}else{t=System.nanoTime();b=compact(q,entries,docs,stop);compactNs+=System.nanoTime()-t;t=System.nanoTime();a=full(q,docs,stop);fullNs+=System.nanoTime()-t;}guard(stop);if(same(a,b))matches++;if(query.expected>=0){positives++;if(a.hits.get(0).id==query.expected)correct++;}candidates+=b.candidates;max=Math.max(max,b.candidates);qCount++;}
        guard(stop);return new Report(docs.size(),qCount,matches,correct,positives,candidates,max,encodeNs/1_000_000L,fullNs/1000L,compactNs/1000L);
    }
}