package salve.core.evaluation;

import java.nio.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Deterministic isolated cross-modal trial, not a memory index. */
public final class MultimodalEmbeddingBenchmark {
    private MultimodalEmbeddingBenchmark(){}
    public static boolean isCommand(String s){return s!=null&&s.length()<=80&&(s.trim().equalsIgnoreCase("Comparar embeddings 740M")||s.trim().equalsIgnoreCase("Comparar embeddings 740M."));}
    public static boolean isMixedCommand(String s){return s!=null&&s.length()<=80&&(s.trim().equalsIgnoreCase("Comparar embeddings 740M mixto")||s.trim().equalsIgnoreCase("Comparar embeddings 740M mixto."));}
    public static boolean isGgufAudioCommand(String s){return s!=null&&s.length()<=80&&(s.trim().equalsIgnoreCase("Probar audio GGUF Hexagon")||s.trim().equalsIgnoreCase("Probar audio GGUF Hexagon."));}
    public static boolean isGgufMultimodalCommand(String s){return s!=null&&s.length()<=80&&(s.trim().equalsIgnoreCase("Comparar embeddings GGUF multimodal")||s.trim().equalsIgnoreCase("Comparar embeddings GGUF multimodal."));}
    public static final int COUNT=8, DIMS=768;
    private static final String[] DOC={"Un circulo rojo sobre fondo blanco.","Un cuadrado azul sobre fondo blanco.","Un triangulo amarillo sobre fondo blanco.","Una estrella verde sobre fondo blanco.","Una senal continua de tono grave.","Tres golpes secos separados.","Una sirena de tono ascendente.","Un ruido blanco continuo parecido a un siseo."};
    private static final String[] QUERY={"Figura redonda carmesi","Blue square","Figura triangular amarilla","Green star","A steady low pitched tone","Tres golpes de sonido corto","A rising pitch siren","Siseo de ruido aleatorio sostenido"};
    public interface Encoder {float[] text(String s)throws Exception; float[] media(int id)throws Exception;}
    public static final class Result{
        public final int imageToText,audioToText,textToImage,textToAudio;
        public final List<String> rows;
        Result(int it,int at,int ti,int ta,List<String> rows){imageToText=it;audioToText=at;textToImage=ti;textToAudio=ta;this.rows=Collections.unmodifiableList(rows);}
        public String summary(){return "Imagen a texto: "+imageToText+"/4; audio a texto: "+audioToText+"/4; texto a imagen: "+textToImage+"/4; texto a audio: "+textToAudio+"/4.";}
    }
    private static float[] vector(float[] v){if(v==null||v.length!=DIMS)throw new IllegalArgumentException("dimension");double sum=0;for(float x:v){if(!Float.isFinite(x))throw new IllegalArgumentException("nonfinite");sum+=(double)x*x;}if(sum<=0||!Double.isFinite(sum))throw new IllegalArgumentException("norm");float[] out=v.clone();for(int i=0;i<out.length;i++)out[i]/=(float)Math.sqrt(sum);return out;}
    private static double dot(float[] a,float[] b){double s=0;for(int i=0;i<DIMS;i++)s+=(double)a[i]*b[i];return s;}
    private static void guard(BooleanSupplier stop)throws InterruptedException{if(stop.getAsBoolean())throw new InterruptedException();}
    private static int best(float[] query,float[][] corpus,int expected,List<String> rows,String direction){int top=-1;double score=-Double.MAX_VALUE,runner=-Double.MAX_VALUE;for(int j=0;j<COUNT;j++){double v=dot(query,corpus[j]);if(v>score){runner=score;score=v;top=j;}else if(v>runner)runner=v;}boolean tie=Math.abs(score-runner)<1e-6;rows.add(String.format(Locale.ROOT,"%s %d: top=%d, similitud=%.4f, margen=%.4f%s",direction,expected,top,score,score-runner,tie?", empate":""));return !tie&&top==expected?1:0;}
    public static Result run(Encoder enc,BooleanSupplier stop)throws Exception{
        float[][] docs=new float[COUNT][],media=new float[COUNT][];List<String> rows=new ArrayList<>();int it=0,at=0,ti=0,ta=0;
        for(int i=0;i<COUNT;i++){guard(stop);docs[i]=vector(enc.text("title: none | text: "+DOC[i]));guard(stop);media[i]=vector(enc.media(i));}
        for(int i=0;i<COUNT;i++){guard(stop);int m=best(media[i],docs,i,rows,"medio->texto");if(i<4)it+=m;else at+=m;guard(stop);int q=best(vector(enc.text("task: search result | query: "+QUERY[i])),media,i,rows,"texto->medio");if(i<4)ti+=q;else ta+=q;}
        guard(stop);return new Result(it,at,ti,ta,rows);
    }
    /** Exactly two seconds PCM16 mono WAV, procedural test sound, not microphone audio. */
    public static byte[] audioWav(int id){if(id<4||id>=8)throw new IllegalArgumentException("audio id");int rate=16000,n=rate*2;ByteBuffer b=ByteBuffer.allocate(44+n*2).order(ByteOrder.LITTLE_ENDIAN);b.put(new byte[]{'R','I','F','F'}).putInt(36+n*2).put(new byte[]{'W','A','V','E','f','m','t',' '}).putInt(16).putShort((short)1).putShort((short)1).putInt(rate).putInt(rate*2).putShort((short)2).putShort((short)16).put(new byte[]{'d','a','t','a'}).putInt(n*2);Random rand=new Random(1042);for(int i=0;i<n;i++){double t=(double)i/rate,v=0;switch(id){case 4:v=.48*Math.sin(2*Math.PI*180*t);break;case 5:for(double onset:new double[]{.25,.85,1.45}){double d=t-onset;if(d>=0&&d<.07)v=.62*Math.exp(-55*d)*(2*rand.nextDouble()-1); }break;case 6:v=.50*Math.sin(2*Math.PI*(400*t+300*t*t));break;case 7:v=.35*(2*rand.nextDouble()-1);break;}double fade=Math.min(1,Math.min(t,2-t)*50);b.putShort((short)Math.round(Short.MAX_VALUE*v*fade));}return b.array();}
}
