package salve.core.conversation;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Detects an invitation to choose, not a command, tool permission or prescribed preference. */
public final class VoluntaryChoiceFocus {
    private VoluntaryChoiceFocus(){}
    private static final Pattern INVITATION=Pattern.compile(
        "^(?:salve )?(?:que (?:te gustaria|quieres|preferirias) (?:hacer|preguntar|explorar|investigar|aprender)(?: (?:ahora|hoy|despues|sobre eso))?|"
        +"que (?:tema|asunto)(?: del mundo)? te (?:despierta curiosidad|interesa|intriga)(?: (?:ahora|hoy))?|"
        +"que pregunta(?: concreta)? (?:te gustaria|quieres|preferirias) (?:hacer|explorar|investigar|preguntar)(?: (?:sobre eso|hoy|ahora|despues))?)$");
    private static final Pattern MARKS=Pattern.compile("\\p{M}+");
    private static final Pattern PUNCTUATION=Pattern.compile("[^a-z0-9 ]+");
    private static final Pattern SPACES=Pattern.compile("\\s+");
    private static String normalize(String text){
        if(text==null)return "";
        String s=MARKS.matcher(Normalizer.normalize(text,Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
        return SPACES.matcher(PUNCTUATION.matcher(s).replaceAll(" ")).replaceAll(" ").trim();
    }
    public static boolean invited(String input){
        return input!=null&&input.length()<=180&&!input.contains("\n")&&!input.contains("\r")&&INVITATION.matcher(normalize(input)).matches();
    }
    public static String guide(String input){
        return invited(input)?"INVITACION A ELEGIR: aporta tu propia propuesta o pregunta concreta si quieres; si no tienes una preferencia clara, dilo. No copies la pregunta ni afirmes haber investigado sin recibos.\n":"";
    }
    /** Strict current-message echo only. Valid clarifications and short original answers survive. */
    public static String problem(String input,String answer){
        if(!invited(input)||answer==null||answer.length()>200)return null;
        String q=normalize(input).replaceFirst("^salve ",""),a=normalize(answer).replaceFirst("^salve ","");
        return q.equals(a)?"copiaste la pregunta actual sin responder: ofrece una idea propia concreta si quieres, o admite que no tienes una preferencia clara; no se te exige inventar ninguna ni usar herramientas":null;
    }
}
