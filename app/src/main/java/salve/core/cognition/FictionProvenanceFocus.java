package salve.core.cognition;

import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Method hint for an explicitly framed hypothetical exercise with competing sources.
 * Does not classify real memories, invent a source, or select a numerical answer. */
public final class FictionProvenanceFocus {
    private FictionProvenanceFocus(){}
    private static final Pattern EXERCISE=Pattern.compile("\\b(?:ejercicio(?:s)? (?:fictici\\p{L}*|inventad\\p{L}*|hipotetic\\p{L}*)|caso (?:ficticio|inventado|hipotetico)|supongamos|imaginemos|fictional exercise|hypothetical (?:case|exercise)|suppose|in this exercise)\\b");
    private static final Pattern STORY=Pattern.compile("\\b(?:cuento|novela|relato|ficcion|historia (?:inventada|imaginaria)|story|novel|tale|fiction)\\b");
    private static final Pattern SOURCE=Pattern.compile("\\b(?:registro|aviso|notificacion|dato|observacion|anot\\p{L}*|medicion|lectura|confirm\\p{L}*|revision|correg\\p{L}*|error|antes|antigu\\p{L}*|inicial\\p{L}*|previous|record|notice|confirmed|correction|initial|original|earlier)\\b");
    private static final Pattern QUESTION=Pattern.compile("\\?|\\b(?:cual|que|cuanto|cuanta|cuantos|cuantas|distingue|compara|what|which|how many|contrast|distinguish)\\b");
    private static final Pattern OPERATION=Pattern.compile("^(?:por favor )?(?:salve[,: ]+)?(?:crea|narra|inventa|escribe|escribeme|traduce|guarda|busca|consulta|manda|envia|write|invent|translate|send)\\b");
    public static boolean relevant(String input){String q=FastText.foldWords(input);return q.length()<=1200&&!OPERATION.matcher(q).find()&&EXERCISE.matcher(q).find()&&STORY.matcher(q).find()&&SOURCE.matcher(q).find()&&QUESTION.matcher(q).find();}
    public static String instruction(){return "En este ejercicio hipotético conserva separadas las fuentes y su alcance. Identifica qué pide USER: registro anterior, observación o aviso confirmado vigente, ficción o propuesta. No mezcles números ni hechos de una historia con registros observados; una corrección cambia el registro vigente sin borrar el anterior. Si USER se refiere al mismo ejercicio, usa sus datos previos explícitos; no atribuyas el supuesto a la vida real. Responde con el valor y la fuente solicitada, o reconoce si falta evidencia.";}
}