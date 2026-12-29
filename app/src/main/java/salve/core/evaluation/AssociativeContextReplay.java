package salve.core.evaluation;

import java.text.Normalizer;
import java.util.*;
import java.util.function.BooleanSupplier;
import salve.core.ModelResult;
import salve.core.evaluation.ContextContinuityExperiment.Case;
import salve.core.evaluation.ContextContinuityExperiment.Exchange;

/**
 * Synthetic-only second arm. The selector sees only the question and bounded immutable
 * dialogue, never the evaluator's gold index or answer. No model call is needed to choose
 * a reference. The same answer model, prompt, and context size are used in each arm.
 */
public final class AssociativeContextReplay {
    private AssociativeContextReplay() {}
    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "que","cual","cuales","como","cuando","donde","quien","quienes","para","por","del",
            "las","los","una","uno","unos","unas","con","sin","era","eran","fue","fueron","esta",
            "estaba","este","esto","esa","ese","eso","hay","han","hemos","sobre","the","and",
            "was","were","what","which","where","when","who","how","that","this","for","from","with"));

    private static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    public static boolean isCommand(String input) {
        if (input == null || input.length() > 80) return false;
        String t = normalize(input.trim());
        return t.equals("probar contexto asociativo") || t.equals("probar contexto asociativo.");
    }

    private static Set<String> terms(String s) {
        Set<String> result = new HashSet<>();
        for (String token : normalize(s).split("[^\\p{L}\\p{N}]+")) {
            if (token.length() >= 3 && !STOP.contains(token)) result.add(token);
        }
        return result;
    }

    /** Return a real prior pair index, or -1 on no lexical evidence. Never read gold. */
    public static int select(List<Exchange> history, String question) {
        if (history == null || history.size() < 3 || history.size() > ContextContinuityExperiment.MAX_PAIRS
                || history.contains(null) || question == null || question.length() > 600) return -1;
        Set<String> q = terms(question);
        if (q.isEmpty()) return -1;
        List<Set<String>> users = new ArrayList<>(), assistants = new ArrayList<>();
        Map<String,Integer> frequency = new HashMap<>();
        for (Exchange e : history) {
            Set<String> u = terms(e.user), a = terms(e.assistant);
            users.add(u); assistants.add(a);
            Set<String> combined = new HashSet<>(u);
            combined.addAll(a);
            for (String token : combined) frequency.merge(token, 1, Integer::sum);
        }
        int best = -1;
        double bestScore = 0;
        // The latest exchange always survives even if no prior pair matches. Prefer
        // a user's actual declaration over an assistant's unverified paraphrase.
        for (int i=0; i<history.size()-1; i++) {
            double score=0;
            for (String token:q) {
                double weight = 1.0 + Math.log((history.size()+1.0)/(frequency.getOrDefault(token,0)+1.0));
                if (users.get(i).contains(token)) score += weight;
                else if (assistants.get(i).contains(token)) score += weight * 0.25;
            }
            // No relevance by recency alone. Exact ties favour a more recent episode.
            if (score > 0 && score >= bestScore) { best=i; bestScore=score; }
        }
        return best;
    }

    public static final class Fixture {
        final Case example;
        final List<String> naturalForms;
        Fixture(Case example, String... forms) {
            this.example=Objects.requireNonNull(example);
            this.naturalForms=Collections.unmodifiableList(Arrays.asList(forms.clone()));
        }
        /** Pre-registered complete strings only; not an unrestricted semantic judge. */
        boolean acceptedForm(ModelResult answer) {
            if (answer==null || !answer.isSuccess()) return false;
            String value=answerForm(answer.getText());
            if(value.equals(answerForm(example.expected))) return true;
            for(String form:naturalForms) if(value.equals(answerForm(form))) return true;
            return false;
        }
    }

    private static String answerForm(String value) {
        return normalize(value.trim()).replaceAll("[.!?\u00bf\u00a1]+$", "").trim().replaceAll("\\s+", " ");
    }

    private static Exchange x(String u,String a) { return new Exchange(u,a); }
    private static List<Exchange> h(Exchange... e) { return Arrays.asList(e); }

    /** The four original fixtures are frozen. Two additional cases test distinct subjects
     * and language variation; all answer forms are fixed before executing the model. */
    public static List<Fixture> fixtures() {
        List<Case> base=ContextContinuityExperiment.fixtures();
        return Arrays.asList(
            new Fixture(base.get(0),"El cuaderno del taller es violeta","El color del cuaderno del taller es violeta"),
            new Fixture(base.get(1),"La clave corregida es NERAL","La clave del ejercicio es NERAL"),
            new Fixture(base.get(2),"La caja real estaba en el norte","La caja del ejercicio real está en el norte","En el norte"),
            new Fixture(base.get(3),"El examen de física será en mayo","El examen de física es en mayo","En mayo"),
            new Fixture(new Case("E · interlocutores distintos",h(
                    x("Mara dejó un paraguas verde en la tienda.","Entiendo, el paraguas de Mara."),
                    x("Lucas dejó un paraguas gris en la estación.","Entiendo, es el de Lucas."),
                    x("Hoy cocinaré sopa.","Buena idea."),
                    x("Luego leeremos.","De acuerdo.")),
                    "¿De qué color era el paraguas de Mara?",0,"verde"),
                    "El paraguas de Mara era verde","El paraguas de Mara es verde"),
            new Fixture(new Case("F · contexto en inglés",h(
                    x("The library shelf code is PINE.","The library shelf."),
                    x("The kitchen shelf code is OAK.","A different shelf."),
                    x("Tomorrow I will walk.","Enjoy your walk."),
                    x("I packed a raincoat.","Good plan.")),
                    "What is the code of the library shelf?",0,"PINE"),
                    "The library shelf code is PINE","The code is PINE"));
    }

    public static final class Result {
        public final List<ContextContinuityExperiment.Trial> trials;
        public final int total, baselineAccepted, candidateAccepted, fallbackCount;
        public final boolean interrupted;
        public final long selectionNanos;
        Result(List<ContextContinuityExperiment.Trial> t,int total,int ba,int ca,int fallback,
               boolean interrupted,long nanos) {
            trials=Collections.unmodifiableList(new ArrayList<>(t));this.total=total;
            baselineAccepted=ba;candidateAccepted=ca;fallbackCount=fallback;
            this.interrupted=interrupted;selectionNanos=nanos;
        }
        public String summary() {
            StringBuilder s=new StringBuilder("Experimento asociativo (solo diálogo sintético; sin memoria real).\n");
            int b=0,a=0,bf=0,af=0; long bm=0,am=0,bc=0,ac=0;
            for(ContextContinuityExperiment.Trial t:trials) {
                if(t.baselineCorrect)b++;if(t.candidateCorrect)a++;
                if(t.baselineFound)bf++;if(t.candidateFound)af++;
                bm+=t.baselineMillis;am+=t.candidateMillis;bc+=t.baselineChars;ac+=t.candidateChars;
                s.append(t.id).append(": referencia ").append(t.selectedPair<0?"ninguna (recencia)":"p"+t.selectedPair)
                 .append("; base «").append(t.baselineAnswer).append("», asociación «")
                 .append(t.candidateAnswer).append("», esperado «").append(t.expected).append("».\n");
            }
            int n=trials.size();
            return s.append("Pares completos: ").append(n).append('/').append(total)
             .append(interrupted?" (interrumpido; no evaluación completa).\n":".\n")
             .append("Evidencia incluida base/asociación: ").append(bf).append('/').append(n).append(" y ").append(af).append('/').append(n)
             .append(".\nRespuestas exactas: ").append(b).append('/').append(n).append(" y ").append(a).append('/').append(n)
             .append(".\nExactas o frase completa prevista: ").append(baselineAccepted).append('/').append(n).append(" y ").append(candidateAccepted).append('/').append(n)
             .append(". Sin referencia: ").append(fallbackCount)
             .append(".\nInferencia ms base/asociación: ").append(bm).append(" / ").append(am)
             .append("; selección local ms: ").append(selectionNanos/1_000_000.0)
             .append(". Caracteres: ").append(bc).append(" / ").append(ac)
             .append(".\nLas frases previstas no son un juez semántico universal. No cambié la conversación habitual ni los recuerdos.").toString();
        }
    }

    public static Result run(List<Fixture> cases, ContextContinuityExperiment.Model model, BooleanSupplier stop) {
        if(cases==null||cases.isEmpty()||cases.size()>6||cases.contains(null)||model==null||stop==null)
            throw new IllegalArgumentException("Invalid bounded associative replay");
        List<ContextContinuityExperiment.Trial> done=new ArrayList<>();
        int ba=0,ca=0,fb=0;long nanos=0;
        for(int i=0;i<cases.size();i++) {
            if(stop.getAsBoolean())break;
            Fixture fixture=cases.get(i);Case c=fixture.example;
            long started=System.nanoTime();
            int chosen=select(c.history,c.question);
            long selectionTime=System.nanoTime()-started;
            if(stop.getAsBoolean())break;
            String bp=ContextContinuityExperiment.answerPrompt(c,ContextContinuityExperiment.baseline(c));
            String ap=ContextContinuityExperiment.answerPrompt(c,ContextContinuityExperiment.candidate(c,chosen));
            ModelResult base, alt;
            if((i&1)==0) {
                base=model.generate(bp);if(stop.getAsBoolean())break;
                alt=model.generate(ap);
            } else {
                alt=model.generate(ap);if(stop.getAsBoolean())break;
                base=model.generate(bp);
            }
            if(stop.getAsBoolean())break;
            done.add(new ContextContinuityExperiment.Trial(c,null,chosen,base,alt,bp.length(),ap.length()));
            if(fixture.acceptedForm(base))ba++;if(fixture.acceptedForm(alt))ca++;
            if(chosen<0)fb++;nanos+=selectionTime;
        }
        return new Result(done,cases.size(),ba,ca,fb,done.size()!=cases.size(),nanos);
    }
}
