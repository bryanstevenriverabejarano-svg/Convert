package salve.core.conversation;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Removes only explicit internal prompt headings leaked into ordinary model prose.
 * The following words are preserved verbatim; this is not a response rewrite or a security filter.
 */
public final class InternalHeadingHygiene {
    private static final String NAMES="SELF_MODEL|TASK_STATE|SYSTEM_STATE|ROLE_MAP|USER_INPUT";
    private static final Pattern HEADING=Pattern.compile("^(?:[ \\t]{0,3})(?:#{1,6}[ \\t]+)?(?:"
            +"\\*\\*("+NAMES+"):\\*\\*|\\*\\*("+NAMES+")\\*\\*[ \\t]*:|__("+NAMES+"):__|__("+NAMES+")__[ \\t]*:|("+NAMES+")[ \\t]*:)[ \\t]*");
    private static final Pattern FENCE=Pattern.compile("^[ \\t]{0,3}(\u0060{3,}|~{3,}).*$");
    private static final Pattern TECHNICAL_REQUEST=Pattern.compile("\\b(?:en formato (?:json|yaml|xml|codigo)"
            +"|(?:escribe|escribeme|genera|generame|muestra|muestrame|dame|devuelve|implementa) (?:un |una |el |la |solo )?(?:codigo|script|json|yaml|xml|pseudocodigo|ejemplo de codigo)"
            +"|(?:bloque|fragmento|ejemplo) de codigo)\\b");
    private InternalHeadingHygiene() {}

    public static String clean(String request,String answer){
        if(answer==null||answer.isEmpty())return answer;
        String asked=Normalizer.normalize(request==null?"":request,Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
        if(TECHNICAL_REQUEST.matcher(asked).find())return answer;
        String[] lines=answer.split("\n",-1);
        StringBuilder out=new StringBuilder(answer.length());
        char fenced=0;int fenceLength=0;
        boolean changed=false;
        for(int i=0;i<lines.length;i++){
            String line=lines[i],next=line;
            Matcher fence=FENCE.matcher(line);
            if(fence.matches()){
                String mark=fence.group(1);
                if(fenced==0){fenced=mark.charAt(0);fenceLength=mark.length();}
                else if(mark.charAt(0)==fenced&&mark.length()>=fenceLength&&line.trim().equals(mark))fenced=0;
            }else if(fenced==0){
                Matcher m=HEADING.matcher(line);
                if(m.find()){
                    String label="";
                    for(int group=1;group<=m.groupCount();group++)if(m.group(group)!=null){label=m.group(group);break;}
                    boolean requested=Pattern.compile("(?i)(?<![a-z0-9_])"+label+"(?![a-z0-9_])").matcher(request==null?"":request).find();
                    if(!requested){next=line.substring(m.end());changed=true;}
                }
            }
            if(i>0)out.append('\n');
            out.append(next);
        }
        return changed?out.toString():answer;
    }
}
