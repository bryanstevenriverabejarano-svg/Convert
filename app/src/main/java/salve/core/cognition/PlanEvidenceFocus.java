package salve.core.cognition;

import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Experimental method hint for claims about whether a proposed action actually happened.
 * It does not answer, execute an action, or pronounce whether any real-world event occurred. */
public final class PlanEvidenceFocus {
    private PlanEvidenceFocus() {}
    private static final Pattern PROPOSAL=Pattern.compile("\\b(?:plan(?:es|e\\p{L}*)?|propuest[oa]s?|propus\\p{L}*|propon\\p{L}*|idea|intencion(?:es)?|previst[oa]s?|previa intencion|proyect\\p{L}*|queri(?:a|amos|an)|planned|proposal|proposed|intended|intention|scheduled)\\b");
    private static final Pattern LIMIT=Pattern.compile("\\b(?:no (?:se )?(?:ha |han |habi[ae] |habian )?(?:ejecut\\p{L}*|realiz\\p{L}*|hecho|complet\\p{L}*|llev\\p{L}* a cabo|ocurr\\p{L}*|suced\\p{L}*|consta|confirm\\p{L}*|verific\\p{L}*|sabemos)|sin (?:evidencia|pruebas?|recibo|confirmacion|ejecut\\p{L}*|realiz\\p{L}*|hacerlo)|aun (?:no|pendiente)|todavia (?:no|pendiente)|solo (?:es|era|se)|not (?:yet |been )?(?:executed|done|completed|carried out|performed|confirmed|verified|known|happened)|no (?:evidence|receipt|proof|confirmation)|without (?:evidence|proof|confirmation)|has not|have not|never (?:happened|occurred|done|executed))\\b");
    private static final Pattern QUESTION=Pattern.compile("\\?|\\b(?:podemos|podriamos|puedo|puede|es posible|es correcto|hay constancia|que sabemos|que se sabe|que resultado|afirma|confirma|distingue|can we|can i|is it|did it|has it|do we know|what evidence)\\b");
    private static final Pattern DIRECT_OPERATION=Pattern.compile("^(?:por favor )?(?:salve[,: ]+)?(?:haz|ejecuta|realiza|programa|agenda|reserva|compra|envia|manda|borra|abre|activa|desactiva|busca|crea|write|send|run|execute|book|buy|delete|schedule)\\b");
    public static boolean relevant(String input){
        String s=FastText.foldWords(input);
        return s.length()<=1200&&!DIRECT_OPERATION.matcher(s).find()&&QUESTION.matcher(s).find()&&PROPOSAL.matcher(s).find()&&LIMIT.matcher(s).find();
    }
    public static String instruction(){
        return "Separa lo observado o confirmado, la propuesta pendiente y el resultado hipotético si se ejecutara. "
                +"Una intención o plan no prueba que la acción ocurrió; un cambio no ejecutado no modifica el estado confirmado. "
                +"Antes de afirmar el resultado actual, comprueba si el caso ofrece evidencia de ejecución y distingue la consecuencia condicional de la comprobada. "
                +"Responde al juicio concreto del usuario con los datos del caso; no inventes un recibo, un resultado ni una acción.";
    }
}
