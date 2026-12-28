package salve.core.voice;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import salve.core.conversation.LiveDraft;

/** Speech-only projection of clear presentational markup. Never changes the
 * visible answer, history, code, escaped characters, or ambiguous operators. */
public final class SpeechMarkdownProjection implements LiveDraft.SpeechProjection {
    // Limit unresolved streaming markup to a short lookahead. Literal or malformed
    // stars never hold an entire creative answer. Long/ambiguous spans stay literal.
    static final int MAX_EMPHASIS_SPAN=320;
    private static final Pattern MARKS=Pattern.compile("\\p{M}+");
    private static final Pattern EXACT=Pattern.compile("\\b(?:literal(?:mente)?|verbatim|asteriscos?|comodin(?:es)?|wildcards?|regex|expresion regular|palabra por palabra|en bruto|sin omitir|simbolos? exactos?)\\b");
    private static final Pattern NO_MARKERS=Pattern.compile("\\b(?:sin\\s+asteriscos?|no\\s+(?:leas|digas|pronuncies|menciones|recites|incluyas|uses)\\b.{0,30}\\basteriscos?|(?:omite|quita|elimina|evita|ignora|retira)\\s+(?:los\\s+)?asteriscos?)\\b");
    private static final Pattern EXACT_TECHNICAL=Pattern.compile("\\b(?:lee|leer|recita|copia|pronuncia|dicta)\\b.{0,60}\\b(?:codigo|formula|expresion|operacion|ecuacion)\\b");
    private final boolean literal;
    private SpeechMarkdownProjection(String request){literal=literalRequest(request);}
    public static SpeechMarkdownProjection streaming(String request){return new SpeechMarkdownProjection(request);}
    public static String forSpeech(String text,String request){
        if(text==null||text.isEmpty())return text;
        SpeechMarkdownProjection p=streaming(request);return p.project(text,0,text.length());
    }
    private static boolean literalRequest(String request){
        if(request==null||request.isEmpty())return false;
        String s=MARKS.matcher(Normalizer.normalize(request,Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
        return !NO_MARKERS.matcher(s).find()&&(EXACT.matcher(s).find()||EXACT_TECHNICAL.matcher(s).find());
    }
    @Override public int safeEnd(String full,int from,int end,boolean finished){
        if(literal||finished||from>=end)return end;
        Scan scan=scan(full);
        int safe=end;
        for(Open o:scan.unclosed)if(o.at>=from&&o.at<safe){
            int bullet=o.marker=='*'&&o.len>=2?inlineBulletBefore(full,o.at):-1;
            safe=bullet>=from?bullet:o.at;
        }
        // Model tokens can end at exactly * or ** before the next character
        // arrives. Do not speak a possible formatting opener prematurely.
        int pending=trailingMarker(full);
        if(pending>=from&&pending<safe){
            int bullet=full.charAt(pending)=='*'&&full.length()-pending>=2?inlineBulletBefore(full,pending):-1;
            safe=bullet>=from?bullet:pending;
        }
        // Never split inside a formatting marker run; this is also safe for
        // raw offsets at the MAX_SPEECH_CHARS boundary.
        for(int p=safe;p>from&&p<full.length()&&scan.remove[p]&&scan.remove[p-1];p--)safe=p-1;
        return safe;
    }
    @Override public String project(String full,int from,int end){
        if(literal||from>=end)return full.substring(from,end);
        Scan scan=scan(full);
        StringBuilder out=new StringBuilder(end-from);
        for(int i=from;i<end;i++)if(!scan.remove[i])out.append(full.charAt(i));
        return out.toString();
    }
    private static final class Open {
        final int at,len;final char marker;
        Open(int at,int len,char marker){this.at=at;this.len=len;this.marker=marker;}
    }
    private static final class Scan {
        final boolean[] remove;final List<Open> unclosed;
        Scan(boolean[] remove,List<Open> unclosed){this.remove=remove;this.unclosed=unclosed;}
    }
    private static boolean escaped(String s,int p){
        int n=0;while(p>0&&s.charAt(--p)=='\\')n++;return (n&1)!=0;
    }
    private static int run(String s,int p,char marker){
        int e=p;while(e<s.length()&&s.charAt(e)==marker)e++;return e-p;
    }
    private static boolean leftBoundary(String s,int p){
        if(p==0)return true;char c=s.charAt(p-1);
        return Character.isWhitespace(c)||c==40||c==91||c==123||c==34||c==39||c==0x201c||c==0xab||c==0xa1||c==0xbf;
    }
    private static boolean rightBoundary(String s,int p){
        if(p>=s.length())return true;char c=s.charAt(p);
        return Character.isWhitespace(c)||".,;:!?)]}".indexOf(c)>=0||c==34||c==39||c==0x201d||c==0xbb||c==0x2026;
    }
    /** A flattened Markdown list leader only when the next token is a bold
     * heading. Requires punctuation before the single star and whitespace on
     * both sides; x * y and code stay literal. */
    private static int inlineBulletBefore(String s,int boldStart){
        int p=boldStart;
        while(p>0&&Character.isWhitespace(s.charAt(p-1)))p--;
        if(p==boldStart||p==0||s.charAt(p-1)!='*')return -1;
        int star=p-1;
        if(star==0||!Character.isWhitespace(s.charAt(star-1))||escaped(s,star))return -1;
        p=star;
        while(p>0&&Character.isWhitespace(s.charAt(p-1)))p--;
        return p>0&&".;:!?…".indexOf(s.charAt(p-1))>=0?star:-1;
    }
    private static int trailingMarker(String s){
        int n=s.length();if(n==0)return -1;char c=s.charAt(n-1);
        if(c!='*'&&c!='_')return -1;
        int p=n-1;while(p>0&&s.charAt(p-1)==c)p--;
        if(n-p>3||!leftBoundary(s,p)||escaped(s,p)||codeMask(s)[p])return -1;
        return p;
    }    private static boolean[] codeMask(String s){
        int n=s.length();boolean[] mask=new boolean[n];char fence=0;int fenceLen=0;boolean listContext=false;
        for(int start=0;start<n;){
            int end=s.indexOf('\n',start);if(end<0)end=n;int after=end<n?end+1:end;
            int p=start;while(p<end&&s.charAt(p)==' ')p++;
            boolean indented=p-start>=4||(p<end&&s.charAt(p)=='\t');
            char c=p<end?s.charAt(p):0;int len=p<end?run(s,p,c):0;
            boolean bullet=(c=='*'||c=='-'||c=='+')&&p+1<end&&Character.isWhitespace(s.charAt(p+1))
                    &&!s.substring(p+1,end).trim().isEmpty();
            // Four-space indentation is normally code; an explicit nested
            // marker within a preceding list is the supported exception.
            boolean nested=indented&&listContext&&bullet;
            if(fence!=0){
                Arrays.fill(mask,start,after,true);
                if(c==fence&&len>=fenceLen&&s.substring(p+len,end).trim().isEmpty()){fence=0;fenceLen=0;}
            }else if(!indented&&(c=='`'||c=='~')&&len>=3&&!escaped(s,p)){
                fence=c;fenceLen=len;listContext=false;Arrays.fill(mask,start,after,true);
            }else if(indented&&!nested){Arrays.fill(mask,start,after,true);listContext=false;}
            else if(p<end&&!s.substring(p,end).trim().isEmpty()){listContext=bullet;}
            else{listContext=false;}
            start=after;
        }
        // Inline code: matching backtick runs, or protect the ambiguous rest of
        // an unclosed code span on its current line. Never remove stars in code.
        for(int i=0;i<n;){
            if(mask[i]||s.charAt(i)!='`'||escaped(s,i)){i++;continue;}
            int len=run(s,i,'`'),end=i+len;boolean found=false;
            while(end<n&&!mask[end]){
                if(s.charAt(end)=='`'&&!escaped(s,end)){
                    int next=run(s,end,'`');
                    if(next==len){end+=next;found=true;break;}
                    end+=next;
                }else if(s.charAt(end)=='\n')break;
                else end++;
            }
            if(!found){int line=s.indexOf('\n',i+len);end=line<0?n:line;}
            Arrays.fill(mask,i,end,true);i=Math.max(i+len,end);
        }
        return mask;
    }
    private static Scan scan(String s){
        int n=s.length();boolean[] remove=new boolean[n],code=codeMask(s);
        int[] words=new int[n+1];for(int i=0;i<n;i++)words[i+1]=words[i]+(Character.isLetterOrDigit(s.charAt(i))?1:0);
        // Markdown list leaders at a genuine line start, not a*b or -5.
        // Indented/fenced/inline code was protected above.
        for(int start=0;start<n;){
            int end=s.indexOf('\n',start);if(end<0)end=n;
            int p=start;while(p<end&&s.charAt(p)==' ')p++;
            if(p<end&&!code[p]&&!escaped(s,p)){
                char c=s.charAt(p);
                if((c=='*'||c=='-'||c=='+')&&p+1<end&&Character.isWhitespace(s.charAt(p+1))
                        &&!s.substring(p+1,end).trim().isEmpty()) remove[p]=true;
                // Horizontal asterisk rule is decoration, not a list of symbols.
                int stars=0;boolean only=true;
                for(int q=p;q<end;q++){char k=s.charAt(q);if(k=='*')stars++;else if(!Character.isWhitespace(k)){only=false;break;}}
                if(only&&stars>=3)for(int q=p;q<end;q++)if(s.charAt(q)=='*')remove[q]=true;
            }
            start=end<n?end+1:end;
        }
        List<Open> open=new ArrayList<>();
        for(int i=0;i<n;){
            // Blank paragraph/fenced code ends a possible emphasis span. Do
            // not pair markup across unrelated blocks.
            if(code[i]){if(i==0||s.charAt(i-1)=='\n')open.clear();i++;continue;}
            if(s.charAt(i)=='\n'){
                int p=i+1;while(p<n&&(s.charAt(p)==' '||s.charAt(p)=='\t'||s.charAt(p)=='\r'))p++;
                if(p<n&&s.charAt(p)=='\n')open.clear();
            }
            while(!open.isEmpty()&&i-open.get(0).at>MAX_EMPHASIS_SPAN)open.remove(0);
            char marker=s.charAt(i);
            if((marker!='*'&&marker!='_')||remove[i]||escaped(s,i)){i++;continue;}
            int len=run(s,i,marker),end=i+len;
            if(len>3){i=end;continue;}
            boolean canOpen=leftBoundary(s,i)&&end<n&&!Character.isWhitespace(s.charAt(end));
            boolean canClose=i>0&&!Character.isWhitespace(s.charAt(i-1))&&rightBoundary(s,end);
            int consumed=0;
            if(canClose)while(!open.isEmpty()){
                Open o=open.get(open.size()-1);
                if(o.marker!=marker||o.len>len-consumed||i-o.at>MAX_EMPHASIS_SPAN
                        ||words[i]-words[o.at+o.len]<=0)break;
                Arrays.fill(remove,o.at,o.at+o.len,true);
                Arrays.fill(remove,i+consumed,i+consumed+o.len,true);
                consumed+=o.len;open.remove(open.size()-1);
                if(consumed==len)break;
            }
            if(canOpen&&consumed<len)open.add(new Open(i+consumed,len-consumed,marker));
            i=end;
        }
        // A trailing old/malformed opener is literal rather than a permanent
        // streaming hold. A later closer beyond the same span cannot retroactively
        // remove it because scan() uses the same bound.
        open.removeIf(o->n-o.at>MAX_EMPHASIS_SPAN);
        // Some model/renderer paths flatten a list into one paragraph:
        // "principios. * **Criterio:** ..." is still unmistakable Markdown.
        // Match only after a real paired bold opener was recognized.
        for(int p=0;p+1<n;p++)if(s.charAt(p)=='*'&&s.charAt(p+1)=='*'
                &&remove[p]&&remove[p+1]&&!code[p]&&(p==0||s.charAt(p-1)!='*')){
            int bullet=inlineBulletBefore(s,p);
            if(bullet>=0&&!code[bullet])remove[bullet]=true;
        }
        return new Scan(remove,open);
    }
}