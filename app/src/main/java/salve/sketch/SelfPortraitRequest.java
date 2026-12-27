package salve.sketch;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Explicit portrait target only. Mentioning Salve or Bryan elsewhere does not authorize
 * substituting their own images for an unrelated drawing subject.
 */
public final class SelfPortraitRequest {
    private static final Pattern REGEX_1 = Pattern.compile("[^a-z0-9ñ ]+");
    private static final Pattern COMMAND_TEXT = Pattern.compile("[^a-z0-9ñ ,.;:!?]+");
    private static final Pattern QUOTED = Pattern.compile("«[^»]*»|“[^”]*”|\"[^\"]*\"|'[^']*'");

    public final boolean salve, bryan;
    private SelfPortraitRequest(boolean salve, boolean bryan) { this.salve = salve; this.bryan = bryan; }
    public boolean any() { return salve || bryan; }
    public boolean together() { return salve && bryan; }

    private static final Pattern ACTION = Pattern.compile(
            "\\b(te dibujes|te pintes|te retrates|dibujate|pintate|trazate|retratate|dibujarte|pintarte|retratarte|dibujame|dibujanos|dibujarme|"
            +"dibuja|dibujar|dibujes|pinta|pintar|pintes|pintame|pintanos|traza|trazame|trazar|ilustra|ilustrame|bosqueja|"
            +"(?:hazte|hacerte) (?:un|otro) (?:dibujo|retrato|autorr?etrato)|"
            +"(?:haz|hazme|haznos|hacer|hacerme|quiero ver|quiero|quisiera ver|quisiera) (?:un|otro) "
            +"(?:dibujo|retrato|autorr?etrato)(?: de)?)\\b");
    private static final Pattern NEGATIVE = Pattern.compile("\\b(?:no|nunca|sin)\\b[^.;!?]*$");
    private static final String END="(?=$|[,.;!?]|\\s+(?:y|e|con|junto|junta|juntos|juntas|de (?:perfil|frente|lado|pie|espaldas|cuerpo entero)|en|como|usando|sin|por|para|tambien|sentad[oa]|a cuerpo completo)\\b)";
    private static final String OWN="(?:rostro|cara|cuerpo(?: astral)?|figura|retrato)";
    private static final Pattern SALVE_TARGET=Pattern.compile("^(?:a (?:salve|ti(?: misma)?)|"
            +"tu (?:propi[oa] )?"+OWN+"|(?:un |el )?autorr?etrato|"
            +"(?:un|el|una|la) (?:retrato|dibujo|imagen|"+OWN+") de (?:salve|ti(?: misma)?)|"
            +"como eres tu|tu misma|ti misma)\\b"+END);
    private static final Pattern BRYAN_TARGET=Pattern.compile("^(?:a (?:bryan|mi(?: mism[oa])?)|"
            +"mi (?:propi[oa] )?"+OWN+"|(?:un|el|una|la) (?:retrato|dibujo|imagen|"+OWN+") de (?:bryan|mi(?: mism[oa])?)|"
            +"como soy yo)\\b"+END);
    // A name without "a" may be a direct object only when not a comma-delimited vocative.
    private static final Pattern NAME_TARGET=Pattern.compile("^(salve|bryan)\\b(?=$|\\s+(?:y|e|con|junto|juntos|juntas|en|de (?:perfil|frente|lado|pie|espaldas|cuerpo entero)|como|usando|sin|por|para|tambien)\\b|,\\s*(?:por favor|porfa)\\b)");
    private static final Pattern BOTH_TARGET=Pattern.compile("^(?:(?:a )?(?:nosotros|nosotras)|"
            +"(?:tu|ti) y yo|yo y (?:tu|ti)|(?:un|el) retrato de (?:nosotros|nosotras))\\b"+END);
    private static final Pattern JOIN=Pattern.compile("^(?:y|e|con|junto a|junta a)\\s+");
    private static final Pattern OTHER_SALVE=Pattern.compile("^(?:(?:a|s) ti(?: misma)?|tu(?: misma)?|ti(?: misma)?|salve)\\b"+END);
    private static final Pattern OTHER_BRYAN=Pattern.compile("^(?:a mi(?: mism[oa])?|yo|bryan)\\b"+END);
    private static final Pattern REFLEXIVE_SUFFIX=Pattern.compile("^(?:con|en|de|como|usando|sin|por|tambien|sentad[oa]|a cuerpo completo|juntos|juntas)\\b");

    /**
     * The analyzed subject is deliberately not independent permission to use personal images.
     * Only the actual drawing instruction and its explicit target may enable portrait routing.
     */
    public static SelfPortraitRequest of(String input, String subject) {
        String t=command(input);
        Matcher action=ACTION.matcher(t);
        if(!action.find())return new SelfPortraitRequest(false,false);
        String before=t.substring(0,action.start());
        int split=Math.max(Math.max(before.lastIndexOf('.'),before.lastIndexOf(';')),
                Math.max(before.lastIndexOf('!'),before.lastIndexOf('?')));
        if(NEGATIVE.matcher(before.substring(split+1)).find())return new SelfPortraitRequest(false,false);
        String verb=action.group(1), after=t.substring(action.end()).trim();
        // Preserve comma punctuation. "Dibuja, Salve, un gato" has a vocative, not a portrait.
        after=after.replaceFirst("^,\\s*salve\\s*,\\s*","");
        int stop=firstSentenceEnd(after);if(stop>=0)after=after.substring(0,stop).trim();

        Matcher both=BOTH_TARGET.matcher(after);
        if(both.find())return new SelfPortraitRequest(true,true);
        Matcher s=SALVE_TARGET.matcher(after), b=BRYAN_TARGET.matcher(after), name=NAME_TARGET.matcher(after);
        boolean salve=false,bryan=false;int end=0;
        if(s.find()){salve=true;end=s.end();}
        else if(b.find()){bryan=true;end=b.end();}
        else if(name.find()){
            salve="salve".equals(name.group(1));bryan=!salve;end=name.end();
        }else if(reflexive(verb)&&(after.isEmpty()||REFLEXIVE_SUFFIX.matcher(after).find()
                ||JOIN.matcher(after).find()||after.matches(",\\s*(?:salve|por favor|porfa)"))){
            salve=true;
        }
        // A second explicit portrait target may join the first. "Dos gatos juntos" or
        // "Bryan con un gato" cannot silently turn into Bryan and Salve.
        if(salve||bryan){
            String rest=after.substring(end).trim();
            Matcher join=JOIN.matcher(rest);
            if(join.find()){
                String other=rest.substring(join.end()).trim();
                if(SALVE_TARGET.matcher(other).find()||OTHER_SALVE.matcher(other).find())salve=true;
                if(BRYAN_TARGET.matcher(other).find()||OTHER_BRYAN.matcher(other).find())bryan=true;
            }
        }
        return new SelfPortraitRequest(salve,bryan);
    }

    private static boolean reflexive(String verb){
        return verb.matches("te dibujes|te pintes|te retrates|dibujate|pintate|trazate|retratate|dibujarte|pintarte|retratarte")
                ||verb.startsWith("hazte ")||verb.startsWith("hacerte ")||verb.matches(".*autorr?etrato(?: de)?");
    }
    private static int firstSentenceEnd(String s){
        for(int i=0;i<s.length();i++)if(".;!?".indexOf(s.charAt(i))>=0)return i;
        return -1;
    }
    private static String command(String s){
        String plain=QUOTED.matcher(s==null?"":s).replaceAll(" ");
        String n=FastText.stripMarks(Normalizer.normalize(plain.toLowerCase(Locale.ROOT),Normalizer.Form.NFD));
        return FastText.collapseSpaces(COMMAND_TEXT.matcher(n).replaceAll(" ")).trim();
    }
    public String title() { return together() ? "Bryan y yo" : salve ? "yo, Salve" : "Bryan"; }
    static String normalize(String s) {
        return FastText.collapseSpaces(REGEX_1.matcher(FastText.stripMarks(Normalizer.normalize(
                s == null ? "" : s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD))).replaceAll(" "));
    }
}
