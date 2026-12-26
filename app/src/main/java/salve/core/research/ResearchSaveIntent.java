package salve.core.research;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only an explicit user instruction can turn an ordinary search into a durable memory. */
public final class ResearchSaveIntent {
    public enum Mode { NONE, TEXT, IMAGE, BOTH }
    private static final Pattern COMMAND=Pattern.compile("^(?:salve[ ,]+)?(?:(?:y|ahora|ademas)[ ,]+)?(?:por favor[ ,]+)?(?:guarda(?:lo|la)?|recuerda(?:lo|la)?|archiva(?:lo|la)?|memoriza(?:lo|la)?|conserva(?:lo|la)?)\\b(.*)$");
    private static final Pattern NEGATED=Pattern.compile("\\b(?:no guard|no recuerd|sin guardar|no archiv|no memor)\\w*\\b");
    private static final Pattern IMAGE=Pattern.compile("\\b(?:foto|fotografia|imagen|imagenes)\\b");
    private static final Pattern TEXT=Pattern.compile("\\b(?:investigacion|busqueda|informacion|resultado|datos|texto|explicacion|fuentes)\\b");
    private static final Pattern REFER=Pattern.compile("\\b(?:esto|eso|lo anterior|lo que encontraste|lo que has encontrado|ambos|todo)\\b");
    private static final Pattern MEMORY=Pattern.compile("\\b(?:recuerdos?|memoria|pcloud|archivo)\\b");
    private static final Pattern INITIAL=Pattern.compile("(?iu)\\s+(?:y|ademas)\\s+(?:guarda(?:lo|la)?|recuerda(?:lo|la)?|archiva(?:lo|la)?|memoriza(?:lo|la)?)\\b[^.!?;]*[.!?]?\\s*$");
    private ResearchSaveIntent(){}
    public static Mode followUp(String input){
        String q=normalize(input);
        if(NEGATED.matcher(q).find())return Mode.NONE;
        Matcher c=COMMAND.matcher(q);
        if(!c.matches())return Mode.NONE;
        String subject=c.group(1).trim();
        if(subject.matches(".*\\b(?:mi|mis|nuestro|nuestra|nuestros|nuestras)\\b.*"))return Mode.NONE;
        // "Guarda una foto de Marte" is a new request, not permission to archive the previous image.
        if(subject.matches("^(?:una?|otras?|otros?)\\b.*"))return Mode.NONE;
        boolean image=IMAGE.matcher(subject).find(),text=TEXT.matcher(subject).find();
        if(image&&text)return Mode.BOTH;
        if(image)return Mode.IMAGE;
        if(text)return Mode.TEXT;
        if(REFER.matcher(subject).find()||(subject.matches("^(?:en )?(?:tus |la |tu )?(?:recuerdos?|memoria|pcloud|archivo)$"))||q.matches(".*\\b(?:guardalo|guardala|recuerdalo|recuerdala)\\b.*"))
            return Mode.BOTH;
        return Mode.NONE;
    }
    public static boolean specificallyResearch(String input){
        String q=normalize(input);
        return followUp(input)!=Mode.NONE&&q.matches(".*\\b(?:investigacion|busqueda|fuentes)\\b.*");
    }
    public static Mode initial(String question){
        if(question==null||NEGATED.matcher(normalize(question)).find())return Mode.NONE;
        Matcher m=INITIAL.matcher(question);
        if(!m.find())return Mode.NONE;
        return followUp(m.group().trim().replaceFirst("(?iu)^(?:y|ademas)\\s+",""));
    }
    public static String searchOnly(String question){
        if(question==null||initial(question)==Mode.NONE)return question;
        return INITIAL.matcher(question).replaceFirst("").trim();
    }
    private static String normalize(String s) {
        return s==null?"":Normalizer.normalize(s.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").replaceAll("[^a-z0-9ñ ]+"," ").replaceAll("\\s+"," ").trim();
    }
}
