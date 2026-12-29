package salve.core.evaluation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import salve.core.visual.VisualSemanticRecall;

/** Frozen independent synthetic corpus: swapped object attributes, counts, spoken Spanish/English. */
public final class MultimodalHoldout {
    private MultimodalHoldout() {}
    public static final int COUNT=12;
    private static final String[] DOC={
        "Una taza roja junto a una cuchara azul.","Una taza azul junto a una cuchara roja.",
        "Tres circulos verdes sobre una hoja blanca.","Dos circulos verdes sobre una hoja blanca.",
        "Una casa amarilla con tejado rojo y puerta azul.","Una casa azul con tejado amarillo y puerta roja.",
        "La llave de cobre abre la puerta azul.","El reloj de plata marca las siete.",
        "La mochila verde contiene dos cuadernos.","A red lantern shines beside a wooden chair.",
        "El barco amarillo cruza un lago tranquilo.","La taza blanca contiene agua fria."
    };
    private static final String[] QUERY={
        "Recipiente carmesi con cubierto azul al lado.","A blue cup beside a red spoon.",
        "Three green round shapes on white paper.","Dos figuras redondas verdes.",
        "A yellow house with a crimson roof and blue entrance.","Vivienda azul con cubierta amarilla y entrada roja.",
        "Un objeto metalico que permite entrar por una puerta azul.","A silver timepiece showing seven o clock.",
        "Dos libretas dentro de una bolsa verde.","Una luz roja junto a un asiento de madera.",
        "Embarcacion amarilla sobre agua calmada.","Cold water in a white cup."
    };
    private static final String[] NEG={"Un gato negro sobre la nieve.","A helicopter flying over a mountain.",
        "Una campana que suena nueve veces.","A purple bicycle next to a tree."};
    private static final String[] SHA={
        "2cf6df0371b376017f92e3e2424c6f3921df252e70bfab88bf86029c2be14c3d",
        "b5dafb6e0c2cbd6fe8d583e0693432d81daaa79bf144f13ce249c57cddb20c6d",
        "5e751a083eb9b1a1246103df38f401eae7e1a155e1b18d9186be7bc94fcd6e85",
        "65b474c4678aacbd74ae3e2a5319fa85e4e1aced78dd1879340a36b7b457b54a",
        "7e662c840577a555f5ee23e3f93c27c096da3a16e886218e88af87a7c9ebb866",
        "5e25f9ac40467f809c3cc30b67b8d1c2968d2f7c5a5adee1cf40a3b77be93fd0",
        "e8ee35f326a1204020d41d9c90e6069162a5baff68e90bd956fcc62eee0362b9",
        "ae9ee2aa37453ba3c743eca9fe8f830f9c3bbd7d28a2c8dd287ceecb023e31b4",
        "30312ec4dfef8cc71470d1b47cfee33095d611547cb69b8a273b941c2d6b6eeb",
        "50d97ad59dfc66eb0c1afef218a4e939315025e943463cc017cac66c8e33fbe7",
        "2e2ad1e8b1e1198ab80f1f978bc44961757dce196c7e2073ded761e3d5fd8bb2",
        "0ae96a6cdaa37fdbaba5dbbd9a0c36cef3408bd93f9a9019dc319b044baa259b"
    };
    private static final long[] BYTES={5763,5747,3499,3262,3988,4001,75052,76756,91456,89644,84976,80644};
    public static String filename(int i){if(i<0||i>=COUNT)throw new IllegalArgumentException("fixture");return String.format(Locale.ROOT,i<6?"image%02d.png":"audio%02d.wav",i<6?i+1:i-5);}
    public static String sha(int i){return SHA[i];}
    public static long bytes(int i){return BYTES[i];}
    public static boolean audio(int i){if(i<0||i>=COUNT)throw new IllegalArgumentException("fixture");return i>=6;}
    public static boolean isCommand(String s){return s!=null&&s.length()<=80&&s.trim().equalsIgnoreCase("Comparar recuerdos multimodales independientes");}
    public interface Encoder {float[] text(String s)throws Exception;float[] media(int id)throws Exception;}
    public static final class Result{
        public final int imageToText,audioToText,textToImage,textToAudio;
        public final List<String> rows;
        Result(int it,int at,int ti,int ta,List<String> rows){imageToText=it;audioToText=at;textToImage=ti;textToAudio=ta;this.rows=Collections.unmodifiableList(new ArrayList<>(rows));}
        public String summary(){return "Imagen a texto: "+imageToText+"/6; habla a texto: "+audioToText+"/6; texto a imagen: "+textToImage+"/6; texto a habla: "+textToAudio+"/6.";}
    }
    private static void guard(BooleanSupplier stop)throws InterruptedException{if(stop.getAsBoolean())throw new InterruptedException();}
    private static int best(float[] query,float[][] corpus,int expected,List<String> rows,String direction){
        int top=-1;double score=-Double.MAX_VALUE,runner=-Double.MAX_VALUE;
        for(int j=0;j<COUNT;j++){double v=VisualSemanticRecall.similarity(query,corpus[j]);if(v>score){runner=score;score=v;top=j;}else if(v>runner)runner=v;}
        boolean tie=Math.abs(score-runner)<1e-6;
        rows.add(String.format(Locale.ROOT,"%s %d: top=%d, similitud=%.4f, margen=%.4f%s",direction,expected,top,score,score-runner,tie?", empate":""));
        return expected>=0&&!tie&&top==expected?1:0;
    }
    public static Result run(Encoder enc,BooleanSupplier stop)throws Exception{
        float[][] docs=new float[COUNT][],media=new float[COUNT][];List<String> rows=new ArrayList<>();int it=0,at=0,ti=0,ta=0;
        for(int i=0;i<COUNT;i++){guard(stop);docs[i]=enc.text("title: none | text: "+DOC[i]);guard(stop);media[i]=enc.media(i);}
        for(int i=0;i<COUNT;i++){guard(stop);int m=best(media[i],docs,i,rows,"medio->texto");if(i<6)it+=m;else at+=m;guard(stop);int q=best(enc.text("task: search result | query: "+QUERY[i]),media,i,rows,"texto->medio");if(i<6)ti+=q;else ta+=q;}
        for(String negative:NEG){guard(stop);best(enc.text("task: search result | query: "+negative),media,-1,rows,"sin candidato verdadero");}
        guard(stop);return new Result(it,at,ti,ta,rows);
    }
}
