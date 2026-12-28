package salve.core.cognition;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * Bounded evidence extraction for explicit uncontrolled comparisons. The returned spans are
 * user-reported statements, not independent measurements. This is not a prose truth classifier.
 * No generated answer, no tool execution, no learning claim, and no inferred variables.
 */
final class UncontrolledEvidenceFrame {
    private static final Pattern MEASUREMENT=Pattern.compile("(?<![\\p{L}\\d])([+-]?\\d+(?:[.,]\\d+)?)\\s*(cm|mm|m|km|g|kg|mg|ml|l|s|min|h|preguntas|%)(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CONTROL=Pattern.compile("\\b(?:no (?:controle|controlamos|controlaron|se controlo|se controlaron|medi|medimos|se midio|se midieron)|sin (?:controlar|medir|igualar|ajustar))\\b");
    private static final Pattern HYPOTHETICAL=Pattern.compile("\\b(?:si|supongamos|imagina|imaginemos|hipotetic[oa]|podria|podrian|quizas|tal vez|parece|no sabemos|no se sabe|aproximadamente)\\b");
    private static final Pattern CAUSAL_CLAIM=Pattern.compile("\\b(?:se debe|debido|porque|causa|causo|provoca|provoco|gracias a|factor determinante)\\b");
    // A literal comparison is neither a creative/quoted exercise nor an instruction
    // to recall/store private data. Do not copy such turns into controller metadata.
    private static final Pattern OTHER_SCOPE=Pattern.compile("\\b(?:inventa|imagina|imaginemos|supongamos|escribe|escribeme|cuentame|narra|continua|traduce|repite|recuerda|recordemos|guarda|consulta|busca|recupera|crea|genera|prepara|elabora|exporta|envia|abre|borra|elimina|descarga|historial|recuerdos|pcloud|nube)\\b");
    private static final Pattern INERT_CONTEXT=Pattern.compile("\\b(?:cuento|historia ficticia|personajes?|ficcion|cita textual)\\b");
    private static final Pattern OTHER_NUMBER=Pattern.compile("[0-9]");
    private static final Pattern NEGATED_OBSERVATION=Pattern.compile("\\b(?:no|nunca|ni|tampoco|sin)\\b");
    private static final Pattern LETTER=Pattern.compile("\\p{L}");
    final String reportedComparison, statedControlLimit, firstValue, secondValue, unit;
    private UncontrolledEvidenceFrame(String comparison,String control,String first,String second,String unit) {
        this.reportedComparison=comparison;this.statedControlLimit=control;
        this.firstValue=first;this.secondValue=second;this.unit=unit;
    }
    static UncontrolledEvidenceFrame extract(String input) {
        if(input==null||input.length()>1200||!EpistemicPromptFocus.uncontrolledComparison(input)) return null;
        String foldedInput=FastText.foldWords(input);
        if(OTHER_SCOPE.matcher(foldedInput).find()||INERT_CONTEXT.matcher(foldedInput).find()) return null;
        String observed=null,limit=null,left=null,right=null,unit=null;
        // Split only at sentence boundaries, not decimals. Preserve original literal spans.
        for(String raw:input.split("(?<=[.!?;])\\s+")) {
            String span=raw.trim(), folded=FastText.foldWords(span);
            if(span.isEmpty()) continue;
            if(span.contains("?")||span.contains("¿")) {
                if(MEASUREMENT.matcher(span).find()) return null;
                continue;
            }
            if (span.contains("\"") || span.contains("«") || span.contains("»")) return null;
            if(CONTROL.matcher(folded).find()) {
                if(limit!=null||HYPOTHETICAL.matcher(folded).find()||CAUSAL_CLAIM.matcher(folded).find()
                        ||OTHER_NUMBER.matcher(folded).find()) return null;
                limit=span;
                continue;
            }
            Matcher m=MEASUREMENT.matcher(span);
            List<String> values=new ArrayList<>(),units=new ArrayList<>();
            while(m.find()){values.add(m.group(1));units.add(m.group(2));}
            if(values.isEmpty()) {
                // Refuse an additional numerical statement even when its unit isn't recognized.
                if (OTHER_NUMBER.matcher(folded).find()) return null;
                continue;
            }
            if(observed!=null||values.size()!=2||!units.get(0).equals(units.get(1))
                    ||OTHER_NUMBER.matcher(MEASUREMENT.matcher(span).replaceAll("")).find()
                    ||HYPOTHETICAL.matcher(folded).find()||CAUSAL_CLAIM.matcher(folded).find()
                    ||NEGATED_OBSERVATION.matcher(folded).find()) return null;
            // Do not assume values are attached to two experimental groups unless two explicit
            // conjunctive clauses each contain one measurement.
            String[] clauses=folded.split("\\s+(?:y|mientras que|frente a)\\s+");
            if(clauses.length!=2||count(clauses[0])!=1||count(clauses[1])!=1
                    ||!LETTER.matcher(MEASUREMENT.matcher(clauses[0]).replaceAll("")).find()
                    ||!LETTER.matcher(MEASUREMENT.matcher(clauses[1]).replaceAll("")).find())return null;
            observed=span;left=values.get(0);right=values.get(1);unit=units.get(0);
        }
        return observed==null||limit==null?null:new UncontrolledEvidenceFrame(observed,limit,left,right,unit);
    }
    JsonObject toJson() {
        JsonObject evidence=new JsonObject();
        evidence.addProperty("source","USER_INPUT (declarado por el usuario, no verificado externamente)");
        evidence.addProperty("comparison",reportedComparison);
        evidence.addProperty("control_limit",statedControlLimit);
        evidence.addProperty("first_value",firstValue);
        evidence.addProperty("second_value",secondValue);
        evidence.addProperty("unit",unit);
        return evidence;
    }
    private static int count(String text) {
        Matcher m=MEASUREMENT.matcher(text);int n=0;while(m.find())n++;return n;
    }
}
