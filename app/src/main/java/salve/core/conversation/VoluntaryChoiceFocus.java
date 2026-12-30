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
    // Narrow response-direction test, not a preference classifier. A proposal/decline or
    // a genuine question about the topic must not be rewritten into an invented preference.
    private static final Pattern OWN_OR_DECLINE=Pattern.compile(
        "\\b(?:me gustaria|me interesa|me intriga|me pregunto|quiero|prefiero|preferiria|elijo|elegiria|escogeria|propongo|"
        +"investigaria|exploraria|podria investigar|podria explorar|mi pregunta|mi hipotesis|mi propuesta|"
        +"una pregunta (?:concreta )?seria|podriamos (?:investigar|explorar|probar)|puedo proponerte|"
        +"no tengo|no quiero elegir|no estoy segura|no estoy seguro|no se|no sabria|he pensado)\\b");
    private static final Pattern RECIPIENT=Pattern.compile("\\b(?:te gustaria|te interesa|te intriga|te despierta curiosidad|"
        +"quieres|prefieres|preferirias)\\b");
    private static final Pattern CHOICE_TOPIC=Pattern.compile("\\b(?:que|cual|tema|asunto|aspecto|parte|pregunta|"
        +"investigar|explorar|profundizar|hacer|preguntar|aprender|curiosidad)\\b");
    private static final Pattern DIRECT_DEFLECTION=Pattern.compile("^(?:podrias (?:preguntar|hacer|elegir|explorar|investigar)|"
        +"puedes (?:preguntar|elegir)|pregunta que|dime que)\\b.*");
    private static String normalize(String text){
        if(text==null)return "";
        String s=MARKS.matcher(Normalizer.normalize(text,Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
        return SPACES.matcher(PUNCTUATION.matcher(s).replaceAll(" ")).replaceAll(" ").trim();
    }
    public static boolean invited(String input){
        return input!=null&&input.length()<=180&&!input.contains("\n")&&!input.contains("\r")&&INVITATION.matcher(normalize(input)).matches();
    }
    // Recognize a single explicit declarative self-reference; do not require a second "me".
    // Restrict to the sentence opening so reported quotations and user questions are not choices.
    private static final Pattern DECLARATIVE_INTEREST=Pattern.compile(
        "^(?:el tema|el asunto|lo que) (?:que )?(?:mas )?me (?:interesa|intriga|gusta)(?: ahora| hoy)? es\\b\\s+\\S+|"
        +"^la curiosidad que me despierta(?: ahora| hoy)? es\\b\\s+\\S+");
    private static final Pattern RELATIVE_REVIEW=Pattern.compile(
        "^(?:salve )?(?:y )?de ese tema que pregunta concreta te gustaria (?:investigar|explorar|preguntar|hacer)$");
    static boolean explicitOwnInterest(String answer){
        if(answer==null)return false;
        String t=answer.trim(); if(t.isEmpty() || t.startsWith("\"") || t.startsWith("'") || t.startsWith("«") || t.startsWith("“") || t.startsWith("¿") || t.startsWith("?"))return false;
        return DECLARATIVE_INTEREST.matcher(normalize(t)).find();
    }
    private static boolean reviewInvitation(String input){
        return invited(input)||(input!=null&&input.length()<=180&&!input.contains("\n")&&!input.contains("\r")&&RELATIVE_REVIEW.matcher(normalize(input)).matches());
    }
    public static String guide(String input){
        return invited(input)?"INVITACION A ELEGIR: aporta tu propia propuesta o pregunta concreta si quieres; si no tienes una preferencia clara, dilo. No copies la pregunta ni afirmes haber investigado sin recibos.\n":"";
    }
    /** Strict current-message echo or a clear return of a requested choice to the interlocutor. */
    public static String problem(String input,String answer){
        if(!reviewInvitation(input)||answer==null||answer.length()>1200)return null;
        String q=normalize(input).replaceFirst("^salve ",""),a=normalize(answer).replaceFirst("^salve ","");
        if(q.equals(a))return "copiaste la pregunta actual sin responder: ofrece una idea propia concreta si quieres, o admite que no tienes una preferencia clara; no se te exige inventar ninguna ni usar herramientas";
        if(OWN_OR_DECLINE.matcher(a).find()||explicitOwnInterest(answer))return null;
        String text=answer.trim();
        // A terminal direct question can return the choice. Avoid treating earlier
        // topic questions, quoted text or a clarification as a reciprocal invitation.
        if(text.endsWith("?")){
            int open=text.lastIndexOf('¿');
            if(open<0){int end=text.length()-1;open=Math.max(text.lastIndexOf('.',end-1),Math.max(text.lastIndexOf('!',end-1),text.lastIndexOf('?',end-1)));}
            if(open>=0&&text.substring(0,open).contains("?"))return null;
            String tail=normalize(text.substring(Math.max(0,open+1)));
            if(!tail.matches("^(?:te refieres|quieres decir|me recuerdas)\\b.*")
                    &&RECIPIENT.matcher(tail).find()&&CHOICE_TOPIC.matcher(tail).find())
                return "has devuelto al interlocutor la elección que te ofreció; puedes formular una pregunta o propuesta concreta propia, o decir que no tienes preferencia. No inventes una preferencia, no ejecutes herramientas";
        }
        if(DIRECT_DEFLECTION.matcher(a).matches())
            return "has sugerido al interlocutor que elija en vez de expresar tu decisión; puedes proponer algo concreto o declinar sin inventar una preferencia";
        return null;
    }
}
