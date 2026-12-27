package salve.sketch;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Keep the actual drawing instruction distinct from a greeting or an assistant's name.
 * Only clearly marked vocatives are removed; names inside depicted subjects and quotations stay.
 */
public final class DrawingRequestText {
    private static final Pattern LEADING=Pattern.compile("(?iu)^\\s*salve\\s*,\\s*");
    private static final Pattern LEADING_UNMARKED=Pattern.compile("(?iu)^\\s*salve\\s+(?=(?:por favor\\s+)?(?:dibuja|dibujame|pinta|pintame|ilustra|traza|crea|haz|inventa)\\b)");
    private static final Pattern POST_VERB_VOCATIVE=Pattern.compile("(?iu)(?:(?<=\\bdibuja )|(?<=\\bdibujame )|(?<=\\bpinta )|(?<=\\bilustra ))salve\\s*,\\s*(?=(?:un|una|unos|unas)\\s)");
    private static final Pattern MIDDLE=Pattern.compile("(?iu)\\s*,\\s*salve\\s*,\\s*");
    private static final Pattern TRAILING=Pattern.compile("(?iu)\\s*,\\s*salve\\s*(?=[.;!?:]|$)");
    private static final Pattern QUOTED=Pattern.compile("«[^»]*»|“[^”]*”|\"[^\"]*\"|'[^']*'");
    private static final Pattern SENTENCE=Pattern.compile("[.!?;]+\\s*");
    private static final Pattern ACK=Pattern.compile("^(?:"
            +"me parece (?:una )?(?:idea (?:genial|excelente|buena|fantastica|estupenda)|(?:buena|gran|excelente|genial) idea|genial|excelente|bien|perfecto|estupendo)"
            +"|(?:vale|perfecto|genial|excelente|estupendo|claro|si|de acuerdo|gracias|buena idea|que buena idea)(?: muchas gracias)?)$");
    private static final Pattern DRAW=Pattern.compile(
            "^(?:salve )?(?:por favor )?(?:dibuja|dibujame|pinta|pintame|ilustra|ilustrame|traza|trazame|"
            +"(?:crea|creame|haz|hazme|inventa|inventame) (?:un|una) (?:dibujo|ilustracion|composicion|escena))\\b");
    private static final Pattern REVISION_START=Pattern.compile("^(?:salve )?(?:por favor )?(?:mejoralo|mejorala|rehaz|rehazlo|rehazla|redibuja|redibujalo|redibujala)\\b");
    private static final Pattern REVISION=Pattern.compile(
            REVISION_START.pattern()
            +"|\\b(?:otra version|version (?:nueva|diferente|distinta)|(?:ultimo|anterior) (?:dibujo|boceto)|(?:dibujo|boceto) anterior|mejora el dibujo|rehaz el dibujo|redibuja el dibujo)\\b");
    private static final Pattern IMAGINATION=Pattern.compile("\\b(?:usando|utilizando|empleando|usa|utiliza|emplea|"
            +"con|a partir de|basandote en|recurriendo a) tu (?:propia )?imaginacion\\b");
    private static final Pattern REFERENCES=Pattern.compile("\\b(?:busca|buscar|busques|consulta|consultar|consultes|mira|"
            +"usa|uses|usar|utiliza|utilices|utilizar|emplea|emplees|emplear|con|usando|utilizando|basandote en|basate en|a partir de|desde)"
            +"(?: (?:una|un|la|el|las|los|algunas|algunos|otras|otros|nuevas|nuevos|mas|dos|tres|reales|publicas|visuales|de|en)){0,4}"
            +" (?:referencias?|imagenes?|fotos?|fotografias?|internet|web|google)\\b"
            +"|\\b(?:y|e) (?:tambien |algunas |unas |otras |nuevas )?(?:referencias?\\b|(?:imagenes?|fotos?) (?:de|en) (?:internet|web|google)\\b)"
            +"|\\breferencias? (?:de|en) (?:internet|web|google)\\b");
    private static final Pattern NEGATED_REFERENCE=Pattern.compile("\\b(?:no|sin|nunca)\\s*$");

    private DrawingRequestText() {}

    static String command(String input){
        if(input==null)return "";
        String raw=stripVocatives(input.trim());
        // Remove only conversational acknowledgments before a separate drawing instruction.
        // Never skip an earlier task or narrative merely because a later sentence says "dibuja".
        String remaining=raw;
        for(int i=0;i<2;i++){
            if(DRAW.matcher(normalize(remaining)).find()||REVISION_START.matcher(normalize(remaining)).find())return remaining;
            Matcher end=SENTENCE.matcher(remaining);
            if(!end.find()||!ACK.matcher(normalize(remaining.substring(0,end.start()))).matches())break;
            remaining=remaining.substring(end.end()).trim();
        }
        if(DRAW.matcher(normalize(remaining)).find()||REVISION_START.matcher(normalize(remaining)).find())return remaining;
        return raw;
    }

    public static String stripVocatives(String input){
        String out=replaceOutsideQuotes(input,LEADING,"");
        out=replaceOutsideQuotes(out,LEADING_UNMARKED,"");
        out=replaceOutsideQuotes(out,POST_VERB_VOCATIVE,"");
        out=replaceOutsideQuotes(out,MIDDLE," ");
        return replaceOutsideQuotes(out,TRAILING,"").trim();
    }
    private static String replaceOutsideQuotes(String input,Pattern pattern,String replacement){
        boolean[] quoted=new boolean[input.length()];Matcher quotes=QUOTED.matcher(input);
        while(quotes.find())for(int i=quotes.start();i<quotes.end();i++)quoted[i]=true;
        Matcher m=pattern.matcher(input);StringBuilder out=new StringBuilder();int cursor=0;
        while(m.find()){
            boolean literal=false;
            for(int i=m.start();i<m.end();i++)if(quoted[i]){literal=true;break;}
            if(literal)continue;
            out.append(input,cursor,m.start()).append(replacement);cursor=m.end();
        }
        return out.append(input.substring(cursor)).toString();
    }

    /** Scoped prohibition, not a depicted subject. Keep the full instruction for the composer. */
    private static final Pattern REPERTOIRE_PROHIBITION=Pattern.compile(
            "^(?:no (?:uses|utilices|reutilices|copies|recurras a|saques de)|sin (?:usar|utilizar|reutilizar|copiar|recurrir a)) (?:el |tu |mi )?repertorio(?: ni (?:guardes|almacenes) (?:en )?(?:tus |los )?recuerdos)?$");
    private static final Pattern MEMORY_PROHIBITION=Pattern.compile(
            "^(?:no (?:guardes|almacenes)|sin (?:guardar|almacenar)) (?:en )?(?:tus |los )?recuerdos$");
    private static final Pattern INLINE_REPERTOIRE=Pattern.compile("(?iu)\\s+sin (?:usar|utilizar|reutilizar|copiar|recurrir a) (?:el |tu |mi )?repertorio\\s*$");
    private static final Pattern CONSTRAINT_CLAUSE=Pattern.compile("[.!?;]+\\s*|,\\s*");
    static boolean forbidsRepertoire(String input) {
        String raw=QUOTED.matcher(command(input)).replaceAll(" ");
        for(String clause:CONSTRAINT_CLAUSE.split(raw))
            if(REPERTOIRE_PROHIBITION.matcher(normalize(clause)).matches()||INLINE_REPERTOIRE.matcher(clause).find())return true;
        return false;
    }
    /** Only remove complete standalone negative policy clauses from the motif lookup text. */
    static String subjectCommand(String input) {
        String raw=command(input);
        Matcher split=CONSTRAINT_CLAUSE.matcher(raw);
        StringBuilder out=new StringBuilder(); int cursor=0;
        while(split.find()) {
            String clause=raw.substring(cursor,split.start());
            String normalized=normalize(QUOTED.matcher(clause).replaceAll(" "));
            if(!REPERTOIRE_PROHIBITION.matcher(normalized).matches()&&!MEMORY_PROHIBITION.matcher(normalized).matches())
                out.append(stripInline(clause)).append(split.group());
            cursor=split.end();
        }
        String last=raw.substring(cursor);
        String normalized=normalize(QUOTED.matcher(last).replaceAll(" "));
        if(!REPERTOIRE_PROHIBITION.matcher(normalized).matches()&&!MEMORY_PROHIBITION.matcher(normalized).matches())out.append(stripInline(last));
        return out.toString().trim();
    }

    private static String stripInline(String clause) {
        return replaceOutsideQuotes(clause,INLINE_REPERTOIRE,"");
    }

    static boolean ownImagination(String input){
        String text=normalize(QUOTED.matcher(command(input)).replaceAll(" "));
        return (DRAW.matcher(text).find()||REVISION_START.matcher(text).find())&&IMAGINATION.matcher(text).find();
    }
    static boolean revision(String input){return REVISION.matcher(normalize(command(input))).find();}

    /** Positive external-reference requests win over an imaginative style instruction.
     * "Sin usar referencias" and "no consultes fotos" are not positive requests.
     */
    static boolean requestsReferences(String input){
        String text=normalize(QUOTED.matcher(input==null?"":input).replaceAll(" "));
        Matcher m=REFERENCES.matcher(text);
        while(m.find()){
            if(!NEGATED_REFERENCE.matcher(text.substring(0,m.start())).find())return true;
        }
        return false;
    }

    /** A model's name/translation may not introduce the assistant as a subject absent from the request. */
    public static boolean preservesExplicitName(String requested,String proposed){
        Pattern name=Pattern.compile("\\bsalve\\b");
        return !name.matcher(normalize(proposed)).find()||name.matcher(normalize(requested)).find();
    }

    private static String normalize(String value){
        return Normalizer.normalize(value==null?"":value,Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9ñ ]+"," ").trim().replaceAll("\\s+"," ");
    }
}
