package salve.core;

import java.util.regex.Pattern;

/**
 * Quita el «pensamiento en voz alta» de los modelos que lo hacen: bloques {@code <think>…</think>}
 * (Qwen 3 / 3.5) y canales {@code <|channel>…<channel|>} (Gemma 4). Salve dice y guarda solo la
 * respuesta. El motor ya les pide contestar sin pensar; esto es la red por si alguno piensa igualmente.
 * Lógica pura para pruebas JVM.
 */
public final class ThinkingFilter {
    private static final Pattern MARKER=Pattern.compile("(?i)<think>|</think>|<\\|channel>|<channel\\|>|<\\|turn>(?:model|user|system)?\\n?|<turn\\|>");
    private static final String[] PREFIXES={"<think>","</think>","<|channel>","<channel|>","<|turn>","<turn|>"};

    private ThinkingFilter() { }

    public static String strip(String text) {
        if (text == null) return null;
        String original=text;
        int partial=0;
        for(String marker:PREFIXES) for(int n=marker.length()-1;n>=1;n--)
            if(text.length()>=n && text.regionMatches(true,text.length()-n,marker,0,n)) {partial=Math.max(partial,n);break;}
        if(partial>0) text=text.substring(0,text.length()-partial);
        java.util.regex.Matcher m=MARKER.matcher(text);
        java.util.ArrayDeque<String> stack=new java.util.ArrayDeque<>();
        StringBuilder visible=new StringBuilder(); int cursor=0;
        boolean marked=false;
        while(m.find()) {
            marked=true;
            if(stack.isEmpty()) visible.append(text,cursor,m.start());
            String token=m.group().toLowerCase(java.util.Locale.ROOT);
            if(token.equals("<think>") || token.equals("<|channel>")) {
                stack.push(token);
            } else if(token.equals("</think>") || token.equals("<channel|>")) {
                String expected=token.equals("</think>")?"<think>":"<|channel>";
                if(stack.isEmpty()) visible.setLength(0); // orphan: preceding output was not public
                else if(!stack.peek().equals(expected)) return visible.toString().trim(); // malformed, no suffix
                else stack.pop();
            }
            cursor=m.end();
        }
        if(!marked)return text;
        if(stack.isEmpty())visible.append(text,cursor,text.length());
        return visible.toString().trim();
    }
}
