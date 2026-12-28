package salve.core.autonomy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Conservative independent grounding for an explicit, labelled integer scheduling problem.
 * Unsupported wording is not guessed, and this class never solves the problem.
 */
public final class ParallelScheduleGrounding {
    private static final Pattern HEAD = Pattern.compile("^(?:(?:con|hay|tenemos|tengo)\\s+)?([1-8])\\s+(?:trabajadores|robots|procesadores|maquinas)\\s*[.:;,-]\\s*");
    private static final Pattern TASK = Pattern.compile("\\b(?:tarea\\s+)?([a-z])\\s+(?:dura|tarda)\\s+([1-9][0-9]{0,4})(?:\\s+(minutos?|horas?|segundos?))?\\b");
    private static final Pattern DEP = Pattern.compile("^(?:solo\\s+)?(?:despues de|depende de|tras)\\s+([a-z](?:(?:\\s*,\\s*|\\s+y\\s+)[a-z])*)$");
    private static final Pattern END = Pattern.compile("^(?:calcula|encuentra|determina|cual es)\\s+(?:el |la )?(?:tiempo minimo|minimo tiempo|menor tiempo|tiempo total|duracion total)"
            + "(?:\\s*(?:y|,)\\s*(?:verifica|comprueba|valida)(?:\\s+(?:el resultado|tu resultado|la solucion))?\\s+con\\s+(?:(?:una|la|tu|un)\\s+)?(?:herramienta|solver|laboratorio))?"
            + "[.!?]?(?:\\s*(?:da|muestra|indica|explica)\\s+(?:los |el |la )?(?:horarios|plan|resultado|solucion)(?:\\s+y\\s+explica)?[.!?]?)?$");
    // Only an explicit, fully labelled independent list can be canonicalized.
    // Do not discard free-form sentences, unknown constraints, or precedence.
    private static final Pattern INDEPENDENCE = Pattern.compile(
            "^(?:(?:todas )?las tareas son independientes|tareas independientes|sin dependencias)\\s*[.:;]\\s*");
    private static final String PLAIN_TASK = "(?:tarea\\s+)?[a-z]\\s+(?:dura|tarda)\\s+[1-9][0-9]{0,4}(?:\\s+(?:minutos?|horas?|segundos?))?";
    private static final Pattern INDEPENDENT_LIST = Pattern.compile(
            "^(" + PLAIN_TASK + "(?:\\s*[,;]\\s*" + PLAIN_TASK + "){0,8})"
                    + "(?:\\s*[,;]\\s*|\\s+y\\s+)(" + PLAIN_TASK + ")$");

    /**
     * Shared by routing and grounding. A supported explicit independence declaration and
     * final 'y' are syntax, not extra problem constraints. Contradictory or unrecognized
     * text following a declaration is never silently removed.
     */
    static String canonicalIndependentSyntax(String normalized) {
        if (normalized == null || normalized.length() > 1000) return normalized;
        Matcher h = HEAD.matcher(normalized);
        if (!h.find()) return normalized;
        String suffix = normalized.substring(h.end());
        Matcher declaration = INDEPENDENCE.matcher(suffix);
        boolean declaredIndependent = declaration.find();
        if (declaredIndependent) suffix = suffix.substring(declaration.end());
        int dot = suffix.indexOf('.');
        if (dot < 0) return declaredIndependent ? "" : normalized;
        String list = suffix.substring(0, dot).trim();
        String tail = suffix.substring(dot + 1).trim().replaceFirst("^[¿¡]+", "");
        Matcher plainList = INDEPENDENT_LIST.matcher(list);
        if (!plainList.matches() || !END.matcher(tail).matches())
            return declaredIndependent ? "" : normalized;
        // The entire list matched the narrow grammar, so the final conjunction
        // cannot belong to a dependency or describe an unparsed constraint.
        return normalized.substring(0, h.end()) + plainList.group(1) + ", " + plainList.group(2)
                + ". " + tail;
    }

    private ParallelScheduleGrounding() {}

    public static JsonObject parse(String input) {
        Interpretation interpreted=interpret(input);
        return interpreted==null?null:interpreted.data();
    }

    public static final class Interpretation {
        private final JsonObject data;
        public final List<String> labels;
        public final ContextualUnitScope.Resolution units;
        Interpretation(JsonObject data,List<String> labels,ContextualUnitScope.Resolution units){
            this.data=data.deepCopy(); this.labels=Collections.unmodifiableList(new ArrayList<>(labels)); this.units=units;
        }
        public JsonObject data(){return data.deepCopy();}
        public String note(){
            StringBuilder b=new StringBuilder("Orden de tareas: "+String.join(", ",labels).toUpperCase(Locale.ROOT)+". ");
            if(units.status==ContextualUnitScope.Status.ABSENT)return b.append("Unidad de tiempo no explicitada; muestro unidades de duración.").toString();
            b.append("Unidad: ").append(units.commonUnit()).append(".");
            List<String> inferred=new ArrayList<>();
            for(int i=0;i<units.fields.size();i++)if(units.fields.get(i).origin==ContextualUnitScope.Origin.INFERRED)inferred.add(labels.get(i).toUpperCase(Locale.ROOT));
            if(!inferred.isEmpty())b.append(" Unidad compartida inferida en ").append(String.join(", ",inferred)).append(".");
            return b.toString();
        }
    }

    public static Interpretation interpret(String input) {
        if (input == null || input.length()>1000
                || !"parallel_schedule".equals(AutonomousToolCommand.offeredFamilyFor(input))) return null;
        String t=Normalizer.normalize(input,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT).replaceAll("\\s+"," ").trim();
        t=canonicalIndependentSyntax(t);
        Matcher header=HEAD.matcher(t);
        if (!header.find()) return null;
        int workers=Integer.parseInt(header.group(1)), begin=header.end();
        int cutoff=t.indexOf('.',begin);
        if(cutoff<0) return null;
        String tail=t.substring(cutoff+1).trim().replaceFirst("^[¿¡]+","");
        if (!END.matcher(tail).matches()) return null;
        // The suffix can request calculation, verification and explanation, not add constraints.
        if (tail.matches(".*\\b(?:excepto|salvo|a condicion|siempre que|ademas\\s+de|no puede|debe empezar|fecha|descanso|prioridad|obligatorio)\\b.*"))
            return null;
        String tasks=t.substring(begin,cutoff).trim();
        Matcher match=TASK.matcher(tasks);
        List<String> names=new ArrayList<>(), dependencies=new ArrayList<>();
        List<Integer> starts=new ArrayList<>(), ends=new ArrayList<>(), duration=new ArrayList<>();
        List<String> suppliedUnits=new ArrayList<>();
        while(match.find()){
            if(names.size()>=PrecedenceScheduleSolver.MAX_TASKS || names.contains(match.group(1))) return null;
            int value=Integer.parseInt(match.group(2));
            if(value>10000) return null;
            suppliedUnits.add(match.group(3));
            names.add(match.group(1));duration.add(value);starts.add(match.start());ends.add(match.end());
        }
        if(names.size()<2||starts.get(0)!=0)return null;
        ContextualUnitScope.Resolution units=ContextualUnitScope.resolve(suppliedUnits);
        if(units.status==ContextualUnitScope.Status.AMBIGUOUS||units.status==ContextualUnitScope.Status.MIXED_EXPLICIT)return null;
        for(int i=0;i<names.size();i++){
            String gap=tasks.substring(ends.get(i),i+1<names.size()?starts.get(i+1):tasks.length()).trim();
            if(i+1<names.size() && !gap.endsWith(",") && !gap.endsWith(";"))return null;
            gap=gap.replaceFirst("[,;]+$","").trim();
            if(gap.isEmpty()){dependencies.add("");continue;}
            Matcher dep=DEP.matcher(gap);
            if(!dep.matches())return null;
            dependencies.add(dep.group(1));
        }
        JsonArray d=new JsonArray(),edges=new JsonArray();
        for(Integer value:duration)d.add(value);
        for(int i=0;i<names.size();i++){
            String dep=dependencies.get(i);
            if(dep.isEmpty())continue;
            Set<Integer> seen=new HashSet<>();
            for(String label:dep.split("\\s*,\\s*|\\s+y\\s+")){
                int from=names.indexOf(label);
                if(from<0||from==i||!seen.add(from))return null;
                JsonArray edge=new JsonArray();edge.add(from);edge.add(i);edges.add(edge);
            }
        }
        JsonObject data=new JsonObject();data.add("durations",d);data.add("edges",edges);data.addProperty("workers",workers);
        return new Interpretation(data,names,units);
    }

    /** Compare order-preserving task durations and exact directed dependency set. */
    public static boolean matches(JsonObject expected, JsonObject proposed) {
        if(expected==null||proposed==null||proposed.size()!=3)return false;
        try{
            if(!expected.get("durations").toString().equals(proposed.get("durations").toString())||
                    !expected.get("workers").toString().equals(proposed.get("workers").toString()))return false;
            Set<String> a=edges(expected),b=edges(proposed);
            return a!=null&&a.equals(b);
        }catch(RuntimeException invalid){return false;}
    }
    private static Set<String> edges(JsonObject object){
        JsonArray array=object.getAsJsonArray("edges");
        Set<String> set=new HashSet<>();
        for(JsonElement edge:array){
            if(!edge.isJsonArray()||edge.getAsJsonArray().size()!=2)return null;
            String key=edge.toString();
            if(!set.add(key))return null;
        }
        return set;
    }
    public static JsonObject challenge(JsonObject data){
        JsonObject challenge=new JsonObject();
        challenge.addProperty("schema",1);challenge.addProperty("id","consulta");
        challenge.addProperty("family","parallel_schedule");challenge.add("input",data.deepCopy());
        JsonObject args=new JsonObject();args.add("challenge",challenge);
        return args;
    }
    /** One bounded mathematical proposal, never a command or arbitrary string from the model. */
    public static final class CheckedProposal {
        private final JsonObject arguments;
        public final boolean corrected;
        public final String explanation,audit;
        CheckedProposal(JsonObject arguments,boolean corrected,String explanation,String audit){
            this.arguments=arguments.deepCopy();this.corrected=corrected;this.explanation=explanation;this.audit=audit;
        }
        public JsonObject arguments(){return arguments.deepCopy();}
    }

    /**
     * If (and only if) the user's complete labelled problem was independently grounded, the
     * rejected proposal can be corrected before any solver execution. No alternative family,
     * untrusted fields, or proposed dependencies become actions. The user sees the discrepancy.
     */
    public static CheckedProposal checkProposal(Interpretation frame, JsonObject proposal){
        if(frame==null)throw new IllegalArgumentException("La petición no se pudo interpretar sin ambigüedad");
        String family="";
        JsonObject proposed=null;
        if(proposal!=null){
            try{
                JsonElement named=proposal.get("family");
                if(named!=null&&named.isJsonPrimitive()&&named.getAsJsonPrimitive().isString())
                    family=named.getAsString();
                if(proposal.has("input")&&proposal.get("input").isJsonObject())proposed=proposal.getAsJsonObject("input");
            }catch(RuntimeException ignored){}
        }
        boolean sameFamily="parallel_schedule".equals(family);
        boolean sameInput=sameFamily&&matches(frame.data(),proposed);
        String visibleFamily=ToolRegistry.families().contains(family)?family:"no reconocida";
        String audit="Familia propuesta: "+visibleFamily+"\nEntrada propuesta: "+proposalSnapshot(proposed)
                +"\nEntrada contrastada con el usuario: "+frame.data()
                +"\nEstado: "+(sameInput?"COINCIDE":"CORREGIDA ANTES DE EJECUTAR");
        if(sameInput)return new CheckedProposal(challenge(frame.data()),false,"",audit);
        String note="Propuesta inicial del modelo (no ejecutada): familia "+visibleFamily+". ";
        if(sameFamily)note+=describeSafe(proposed)+". ";
        else note+="Entrada original: "+proposalSnapshot(proposed)+". No corresponde a una planificación paralela con dependencias. ";
        note+="Datos explícitos de tu petición: "+describeSafe(frame.data())+". "+frame.note()
                +" El controlador corrigió la entrada antes de ejecutar la herramienta; no doy por válida la propuesta original.";
        return new CheckedProposal(challenge(frame.data()),true,note,audit);
    }

    /** Record the actual focused extraction before substituting the verified user frame. */
    public static String auditRecovery(Interpretation frame,JsonObject extracted){
        if(frame==null)throw new IllegalArgumentException("Marco no disponible");
        boolean agrees=matches(frame.data(),extracted);
        return "Extracción focalizada del modelo: "+proposalSnapshot(extracted)
                +"\nDatos explícitos de referencia: "+frame.data()
                +"\nProcedencia de la entrada final: "+(agrees?
                "extracción focalizada del modelo, contrastada con los datos del usuario.":
                "respaldo del controlador: la extracción del modelo no coincidió o no pudo leerse. No es una propuesta validada del modelo.");
    }

    // Persist only bounded, known mathematical fields and numeric literals; never arbitrary
    // model text, identifiers, private data, or tool commands. Invalid fields become null.
    private static final List<String> NUMERIC_KEYS=java.util.Arrays.asList("workers","durations","edges","nodes","source","target",
            "capacity","items","weight","value","jobs","start","end");
    private static String proposalSnapshot(JsonObject proposed){
        String text=numericProjection(proposed,0,new int[]{350}).toString();
        return text.length()<=3000?text:text.substring(0,3000)+"… (resumen acotado)";
    }
    private static JsonElement numericProjection(JsonElement value,int depth,int[] budget){
        if(value==null||depth>4||budget[0]--<=0)return com.google.gson.JsonNull.INSTANCE;
        if(value.isJsonObject()){
            JsonObject out=new JsonObject();
            for(String key:NUMERIC_KEYS)if(value.getAsJsonObject().has(key))
                out.add(key,numericProjection(value.getAsJsonObject().get(key),depth+1,budget));
            return out;
        }
        if(value.isJsonArray()){
            JsonArray out=new JsonArray();int count=0;
            for(JsonElement item:value.getAsJsonArray()){
                if(count++>=90||budget[0]<=0)break;
                out.add(numericProjection(item,depth+1,budget));
            }
            return out;
        }
        if(value.isJsonPrimitive()&&value.getAsJsonPrimitive().isNumber()){
            String number=value.getAsString();
            if(number.matches("-?[0-9]{1,10}(?:\\.[0-9]{1,6})?"))
                return new com.google.gson.JsonPrimitive(new java.math.BigDecimal(number));
        }
        return com.google.gson.JsonNull.INSTANCE;
    }
    private static String describeSafe(JsonObject data){
        if(data==null)return "entrada no interpretable";
        String workers=safeInteger(data.get("workers"),1,8);
        String durations=safeNumbers(data.get("durations"),10,1,10000);
        String edges="no interpretables";
        JsonElement edgeElement=data.get("edges");
        if(edgeElement!=null&&edgeElement.isJsonArray()&&edgeElement.getAsJsonArray().size()<=90){
            List<String> rendered=new ArrayList<>();
            boolean valid=true;
            for(JsonElement item:edgeElement.getAsJsonArray()){
                if(!item.isJsonArray()||item.getAsJsonArray().size()!=2){valid=false;break;}
                String first=safeInteger(item.getAsJsonArray().get(0),0,9),second=safeInteger(item.getAsJsonArray().get(1),0,9);
                if("?".equals(first)||"?".equals(second)){valid=false;break;}
                rendered.add(first+"→"+second);
            }
            if(valid)edges="["+String.join(", ",rendered)+"]";
        }
        return "trabajadores "+workers+"; duraciones "+durations+"; dependencias por índice "+edges;
    }
    private static String safeNumbers(JsonElement data,int max,int minimum,int maximum){
        if(data==null||!data.isJsonArray()||data.getAsJsonArray().size()>max)return "no interpretables";
        List<String> list=new ArrayList<>();
        for(JsonElement item:data.getAsJsonArray())list.add(safeInteger(item,minimum,maximum));
        return "["+String.join(", ",list)+"]";
    }
    private static String safeInteger(JsonElement input,int minimum,int maximum){
        if(input==null||!input.isJsonPrimitive()||!input.getAsJsonPrimitive().isNumber())return "?";
        String value=input.getAsString();
        if(!value.matches("[0-9]{1,5}"))return "?";
        int n=Integer.parseInt(value);
        return n>=minimum&&n<=maximum?value:"?";
    }

    /** Native syntax only, never evidence of a correct interpretation. */
    public static String gbnf() {
        return "root ::= \"{\" ws \"\\\"durations\\\"\" ws \":\" ws \"[\" ws duration (ws \",\" ws duration){1,9} ws \"]\" ws \",\" ws \"\\\"edges\\\"\" ws \":\" ws \"[\" ws (edge (ws \",\" ws edge)*)? ws \"]\" ws \",\" ws \"\\\"workers\\\"\" ws \":\" ws [1-8] ws \"}\" ws\n"
                + "edge ::= \"[\" ws [0-9] ws \",\" ws [0-9] ws \"]\"\n"
                + "duration ::= [1-9] [0-9]{0,3} | \"10000\"\n"
                + "ws ::= [ \\t\\r\\n]*\n";
    }

    public static String extractionPrompt(String input){
        return "Extrae datos explícitos, no resuelvas. Tareas en orden de aparición, índices 0..n-1, aristas "
                + "[predecesora,sucesora]; durations en ese orden, workers cantidad exacta. Si las unidades son compartidas por una enumeración, respeta los números omitidos en unidad. El orden de presentación no indica dependencia: cada arista requiere una relación explícita entre esas tareas. Si todas son independientes, edges es []. No inventes ni cambies datos. "
                + "Devuelve SOLO JSON con durations (lista de enteros), edges (pares de índices), workers (entero). "
                + "Problema del usuario: "+input;
    }
}
