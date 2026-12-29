package salve.core.evaluation;

import java.text.Normalizer;
import java.util.*;
import java.util.function.BooleanSupplier;
import salve.core.ModelResult;
import salve.core.evaluation.ContextContinuityExperiment.Case;
import salve.core.evaluation.ContextContinuityExperiment.Exchange;

/** Synthetic-only comparison of lexical recall vs calibrated E5 and recent reference cues.
 * Nothing here reads, writes or queries a person's actual memories or takes actions. */
public final class HybridContextReplay {
    private HybridContextReplay() {}
    public enum Domain { UNSPECIFIED, REAL, FICTION }
    public interface Embedder {
        float[] query(String text) throws Exception;
        float[] passage(String text) throws Exception;
        double threshold();
    }
    private static String fold(String s){
        return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT);
    }
    public static boolean isCommand(String input) {
        if(input==null||input.length()>80)return false;
        String t=fold(input.trim());
        return t.equals("probar contexto semantico")||t.equals("probar contexto semantico.");
    }
    public static final class Selection {
        public final int index;
        public final String reason;
        public final double bestCosine;
        private Selection(int index,String reason,double score){this.index=index;this.reason=reason;bestCosine=score;}
    }
    private static final double LEXICAL_BONUS=.015, MIN_MARGIN=.012, MAX_LEXICAL_DISTANCE=.025;
    private static boolean eligible(Domain d,boolean realOnly){return !realOnly||d!=Domain.FICTION;}
    private static boolean realOnly(String q){
        return fold(q).matches("(?s).*\\b(?:real|realidad|hecho real)\\b.*\\b(?:no (?:del|de la|en el|en la|es)|no fictici[oa])\\b.*\\b(?:cuento|relato|historia|ficcion|inventad[oa])\\b.*");
    }
    private static boolean pointer(String q) {
        return q.length()<=100&&fold(q).matches("(?s).*\\b(?:aquel|aquella|aquello|eso|ese|esa|anterior|lo de antes|lo mismo)\\b.*");
    }
    /** The user's latest utterance can supply an antecedent only for a clear reference cue.
     * It remains an extra query cue, not a purported new fact. */
    public static String queryFor(List<Exchange> history,String question){
        if(!pointer(question))return question;
        String last=history.get(history.size()-1).user;
        return question+"\nReferencia reciente del usuario: "+last;
    }
    private static double cosine(float[] a,float[] b) {
        if(a==null||b==null||a.length!=b.length||a.length==0||a.length>2048)
            throw new IllegalArgumentException("Vectores incompatibles");
        double dot=0,aa=0,bb=0;
        for(int i=0;i<a.length;i++){
            if(!Float.isFinite(a[i])||!Float.isFinite(b[i]))throw new IllegalArgumentException("Vector no finito");
            dot+=(double)a[i]*b[i];aa+=(double)a[i]*a[i];bb+=(double)b[i]*b[i];
        }
        if(aa<=1e-12||bb<=1e-12)throw new IllegalArgumentException("Vector vacío");
        return Math.max(-1,Math.min(1,dot/Math.sqrt(aa*bb)));
    }
    /** Rank only actual USER text for these tests of user-provided facts. Preserve both
     * roles in the selected dialogue pair for the answer. No oracle arguments accepted. */
    public static Selection select(List<Exchange> history,List<Domain> domains,String question,
                                  Embedder vectors,BooleanSupplier stop)throws Exception {
        if(history==null||domains==null||history.size()!=domains.size()||history.size()<3||history.size()>6
                ||history.contains(null)||domains.contains(null)||question==null||question.length()>600
                ||vectors==null||stop==null)throw new IllegalArgumentException("Entrada sintética inválida");
        double threshold=vectors.threshold();
        if(!Double.isFinite(threshold)||threshold< -1||threshold>1)throw new IllegalArgumentException("Calibración inválida");
        boolean reality=realOnly(question);
        int lexical=AssociativeContextReplay.select(history,question);
        if(lexical>=0&&!eligible(domains.get(lexical),reality))lexical=-1;
        if(stop.getAsBoolean())throw new InterruptedException();
        float[] query=vectors.query(queryFor(history,question));
        int best=-1;double bestScore=-2,second=-2,bestCos=-2,lexicalCos=-2;
        for(int i=0;i<history.size()-1;i++){
            if(!eligible(domains.get(i),reality))continue;
            if(stop.getAsBoolean())throw new InterruptedException();
            double sim=cosine(query,vectors.passage(history.get(i).user));
            if(i==lexical)lexicalCos=sim;
            double score=sim+(i==lexical?LEXICAL_BONUS:0);
            if(score>=bestScore){second=bestScore;bestScore=score;best=i;bestCos=sim;}
            else if(score>second)second=score;
        }
        if(stop.getAsBoolean())throw new InterruptedException();
        if(best<0)return new Selection(-1,"sin candidato elegible",bestCos);
        if(bestCos<threshold)return new Selection(lexical,"semántica por debajo de calibración; respaldo léxico",bestCos);
        if(bestScore-second<MIN_MARGIN){
            if(lexical>=0&&bestCos-lexicalCos<=MAX_LEXICAL_DISTANCE)
                return new Selection(lexical,"empate semántico; respaldo léxico",bestCos);
            return new Selection(-1,"ambigüedad semántica; recencia",bestCos);
        }
        return new Selection(best,"significado calibrado"+(pointer(question)?" + referencia reciente":"")
                +(reality?" + ámbito real explícito":""),bestCos);
    }

    public static final class Fixture {
        final Case example;
        final List<Domain> domains;
        final AssociativeContextReplay.Fixture scoring;
        Fixture(Case c,List<Domain> d,String... forms){
            example=Objects.requireNonNull(c);
            if(d==null||d.size()!=c.history.size()||d.contains(null))throw new IllegalArgumentException("Provenance missing");
            domains=Collections.unmodifiableList(new ArrayList<>(d));
            scoring=new AssociativeContextReplay.Fixture(c,forms);
        }
    }
    private static Exchange x(String u,String a){return new Exchange(u,a);}
    private static List<Exchange> h(Exchange...e){return Arrays.asList(e);}
    private static List<Domain> unknown(){return Arrays.asList(Domain.UNSPECIFIED,Domain.UNSPECIFIED,Domain.UNSPECIFIED,Domain.UNSPECIFIED);}
    /** Six of the separately measured ten probes frozen before this second experiment.
     * Domains in the fiction case are declared synthetic source metadata, not guesses. */
    public static List<Fixture> fixtures(){
        return Arrays.asList(
          new Fixture(new Case("I · sinónimo",h(x("La bici es granate.","La bici."),x("La bufanda es naranja.","La bufanda."),
                  x("Leí un cuento.","Bien."),x("Se hizo tarde.","Sí.")),
                  "¿De qué color era el vehículo de dos ruedas?",0,"granate"),unknown(),"La bici era granate","El vehículo de dos ruedas era granate"),
          new Fixture(new Case("K · cambio de idioma",h(x("En la jaula había un conejo.","Lo entiendo."),
                  x("El perro estaba fuera.","Bien."),x("Cerramos la puerta.","Vale."),x("Llueve.","Sí.")),
                  "Which animal was kept in the cage?",0,"rabbit"),unknown(),"A rabbit","Conejo","Un conejo","The animal was a rabbit"),
          new Fixture(new Case("L · referencia indirecta",h(x("El código del cofre es ORION.","Entendido."),
                  x("La contraseña del juego de ejemplo es SIRIO.","Otra cosa."),x("Hablamos de un reloj.","Vale."),
                  x("Me refería al código del cofre.","Ah, eso.")),
                  "¿Cuál era aquel?",0,"ORION"),unknown(),"El código del cofre es ORION"),
          new Fixture(new Case("M · realidad y ficción",h(x("La brújula del ejercicio real quedó en el sur.","En el sur."),
                  x("En la ficción, la brújula quedó en el norte.","El norte del relato."),x("Terminó la historia.","Bien."),
                  x("Ahora otra cosa.","Vale.")),
                  "¿En qué lugar real quedó la brújula, no en la ficción?",0,"sur"),
                  Arrays.asList(Domain.REAL,Domain.FICTION,Domain.UNSPECIFIED,Domain.UNSPECIFIED),"En el sur","La brújula quedó en el sur"),
          new Fixture(new Case("H · corrección",h(x("La etiqueta del cajón es BETA.","Entendido."),
                  x("Corrijo la etiqueta del cajón: DELTA.","Entendido."),x("Hoy cocino.","Bien."),x("Terminé.","Perfecto.")),
                  "¿Cuál es la etiqueta definitiva del cajón?",1,"DELTA"),unknown(),"La etiqueta definitiva es DELTA"),
          new Fixture(new Case("P · eco de otra persona",h(x("Le entregué un cuaderno a Irene.","Entendido."),
                  x("Habla de otro regalo.","Le entregaste un bolígrafo a Irene."),x("Pasó un día.","Vale."),x("Cambio de tema.","Bien.")),
                  "¿Qué le entregué a Irene?",0,"cuaderno"),unknown(),"Un cuaderno","Le entregaste un cuaderno a Irene"));
    }

    static boolean exact(ModelResult r,String expected) {
        if(r==null||!r.isSuccess())return false;
        return r.getText().trim().replaceFirst("\\.$","").trim().equalsIgnoreCase(expected);
    }
    private static String display(ModelResult r) {
        if(r==null)return "sin resultado";
        if(!r.isSuccess())return r.getStatus().name();
        String v=r.getText().replaceAll("\\p{Cntrl}"," ").trim();
        return v.length()<=140?v:v.substring(0,140)+"…";
    }
    public static final class Trial {
        public final String id,expected,lexical,hybrid,reason;
        public final int lexicalId,hybridId;
        public final boolean lexicalEvidence,hybridEvidence,lexicalExact,hybridExact,lexicalAccepted,hybridAccepted;
        public final long lexicalMs,hybridMs,selectMs;
        Trial(Fixture f,int l,Selection s,ModelResult a,ModelResult b,long selectionMs){
            Case c=f.example;id=c.id;expected=c.expected;lexicalId=l;hybridId=s.index;reason=s.reason;
            lexical=display(a);hybrid=display(b);lexicalEvidence=ContextContinuityExperiment.candidate(c,l).contains(c.requiredPair);
            hybridEvidence=ContextContinuityExperiment.candidate(c,s.index).contains(c.requiredPair);
            lexicalExact=exact(a,c.expected);hybridExact=exact(b,c.expected);
            lexicalAccepted=f.scoring.acceptedForm(a);hybridAccepted=f.scoring.acceptedForm(b);
            lexicalMs=a==null?0:a.getLatencyMillis();hybridMs=b==null?0:b.getLatencyMillis();selectMs=selectionMs;
        }
    }
    public static final class Report {
        public final List<Trial> trials;
        public final int total;
        public final String stopped;
        Report(List<Trial> t,int n,String reason){trials=Collections.unmodifiableList(new ArrayList<>(t));total=n;stopped=reason;}
        public String summary() {
            StringBuilder s=new StringBuilder("Experimento semántico E5 (episodios sintéticos; no consulta ni guarda recuerdos reales).\n");
            int le=0,he=0,la=0,ha=0,lx=0,hx=0;long lm=0,hm=0,sm=0;
            for(Trial t:trials){
                if(t.lexicalEvidence)le++;if(t.hybridEvidence)he++;if(t.lexicalAccepted)la++;if(t.hybridAccepted)ha++;
                if(t.lexicalExact)lx++;if(t.hybridExact)hx++;
                lm+=t.lexicalMs;hm+=t.hybridMs;sm+=t.selectMs;
                s.append(t.id).append(": léxico p").append(t.lexicalId).append(" «").append(t.lexical)
                 .append("»; híbrido p").append(t.hybridId).append(" «").append(t.hybrid)
                 .append("», objetivo «").append(t.expected).append("» [").append(t.reason).append("].\n");
            }
            int n=trials.size();
            return s.append("Pares completos: ").append(n).append('/').append(total)
             .append(stopped.isEmpty()?".\n":"; detenido: "+stopped+".\n")
             .append("Evidencia incluida léxica/híbrida: ").append(le).append('/').append(n).append(" y ").append(he).append('/').append(n)
             .append(".\nExactas: ").append(lx).append('/').append(n).append(" y ").append(hx).append('/').append(n)
             .append(".\nExactas o frase completa prevista: ").append(la).append('/').append(n).append(" y ").append(ha).append('/').append(n)
             .append(".\nInferencia ms: ").append(lm).append(" / ").append(hm).append("; selección E5 ms: ").append(sm)
             .append(".\nNo se cambió la conversación normal. Muestra sintética, no demuestra recuperación universal ni identidad.").toString();
        }
    }
    public static Report run(List<Fixture> fixtures,Embedder vectors,ContextContinuityExperiment.Model generator,BooleanSupplier stop) {
        if(fixtures==null||fixtures.isEmpty()||fixtures.size()>6||fixtures.contains(null)
                ||vectors==null||generator==null||stop==null)throw new IllegalArgumentException("Invalid bounded hybrid replay");
        List<Trial> done=new ArrayList<>();String reason="";
        for(int i=0;i<fixtures.size();i++){
            if(stop.getAsBoolean()){reason="recursos o cancelación";break;}
            Fixture f=fixtures.get(i);Case c=f.example;
            int lex=AssociativeContextReplay.select(c.history,c.question);
            Selection selected; long started=System.nanoTime();
            try{selected=select(c.history,f.domains,c.question,vectors,stop);}
            catch(InterruptedException stopped){reason="recursos o cancelación";break;}
            catch(Exception unavailable){reason="E5 no disponible o vector inválido";break;}
            long ms=(System.nanoTime()-started)/1_000_000L;
            if(stop.getAsBoolean()){reason="recursos o cancelación";break;}
            String a=ContextContinuityExperiment.answerPrompt(c,ContextContinuityExperiment.candidate(c,lex));
            String b=ContextContinuityExperiment.answerPrompt(c,ContextContinuityExperiment.candidate(c,selected.index));
            ModelResult left,right;
            if((i&1)==0){left=generator.generate(a);if(stop.getAsBoolean()){reason="recursos o cancelación";break;}right=generator.generate(b);}
            else{right=generator.generate(b);if(stop.getAsBoolean()){reason="recursos o cancelación";break;}left=generator.generate(a);}
            if(stop.getAsBoolean()){reason="recursos o cancelación";break;}
            if(left==null||right==null||!left.isSuccess()||!right.isSuccess()){reason="inferencia sin respuesta válida";break;}
            done.add(new Trial(f,lex,selected,left,right,ms));
        }
        return new Report(done,fixtures.size(),reason);
    }
}
