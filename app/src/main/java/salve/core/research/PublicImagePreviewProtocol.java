package salve.core.research;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.sketch.SketchProtocol;

/** Trusted controller tags for transient public images. The tag is never a URL, file path or fetch command. */
public final class PublicImagePreviewProtocol {
    private static final Pattern ANY=Pattern.compile("(?i)\\[{1,2}\\s*salve[_\\s-]*img\\b[^\\]\\n]{0,160}\\]{0,2}");
    private static final Pattern VALID=Pattern.compile("\\[\\[salve_img:([a-f0-9]{32})\\]\\]");
    private PublicImagePreviewProtocol(){}
    public static String tag(String key){return TransientPublicImagePreview.validKey(key)?"[[salve_img:"+key+"]]":"";}
    public static String strip(String text){return text==null?"":ANY.matcher(text).replaceAll("").trim();}
    public static String literalText(String text){
        if(text==null)return "";
        Matcher m=ANY.matcher(text);StringBuffer out=new StringBuffer();
        while(m.find())m.appendReplacement(out,Matcher.quoteReplacement(m.group().replace('[','［').replace(']','］')));
        m.appendTail(out);return out.toString();
    }
    /** Preserve sketch markup and split only text segments that contain valid image tags. */
    public static List<String[]> segments(String display){
        List<String[]> out=new ArrayList<>();
        for(String[] seg:SketchProtocol.segments(display)){
            if(!"text".equals(seg[0])){out.add(seg);continue;}
            Matcher m=VALID.matcher(seg[1]);int cursor=0;
            while(m.find()){
                if(m.start()>cursor)out.add(new String[]{"text",seg[1].substring(cursor,m.start())});
                out.add(new String[]{"image",m.group(1)});cursor=m.end();
            }
            if(cursor<seg[1].length())out.add(new String[]{"text",seg[1].substring(cursor)});
        }
        return out;
    }
}
