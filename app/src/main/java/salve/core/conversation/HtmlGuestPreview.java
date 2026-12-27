package salve.core.conversation;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In-memory public/synthetic practice only. No path, token, export receipt or writer. */
public final class HtmlGuestPreview {
    private static final Pattern REQUEST=Pattern.compile(
            "^(?:salve[ ,:]+)?(?:ensaya|practica)\\s+(?:(?:una\\s+)?p[aá]gina\\s+(?:en\\s+)?html|html)"
            + "\\s+sin\\s+guardar(?:\\s*:.*)?$",
            Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL);
    private static final Pattern COMMAND=Pattern.compile(
            "^(?:salve[ ,:]+)?(?:ensaya|practica)\\s+(?:(?:una\\s+)?p[aá]gina\\s+(?:en\\s+)?html|html)"
            + "\\s+sin\\s+guardar\\s*:\\s*(?:tema|ejemplo)\\s+(?:p[uú]blico|ficticio|sint[eé]tico)\\s*:\\s*(\\S.*)$",
            Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL);
    private static final Pattern PRIVATE=Pattern.compile(
            "\\b(?:mis recuerdos|tus recuerdos|mi familia|sus recuerdos|mi perfil|mis archivos|mis fotos|datos privados|"
            + "contrasena|credenciales?|token|pcloud|clave de acceso|lee mi|busca mis|identifica a bryan)\\b"
            + "|(?:https?|file|content)://|\\.\\./|[a-z]:\\\\");
    private HtmlGuestPreview() { }

    /** Intercept even invalid preview briefs rather than leaking them to generic memory/cloud routing. */
    public static boolean requested(String input) {
        return input!=null&&REQUEST.matcher(input.trim()).matches();
    }

    public static String brief(String input) {
        if(input==null||input.length()>500) return "";
        Matcher m=COMMAND.matcher(input.trim());
        if(!m.matches()) return "";
        String brief=m.group(1).trim();
        String normalized=Normalizer.normalize(brief,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT);
        if(brief.length()>400||PRIVATE.matcher(normalized).find()) return "";
        return brief;
    }

    /** Deliberately not HtmlPageDraft.Draft/Receipt; no filename/hash or pending export identity. */
    public static final class Preview {
        public final String source;
        private Preview(String source) { this.source=source; }
    }

    /** The caller supplies ONLY a resident public-model adapter, never a generic agent/tool loop. */
    public static Preview propose(String input,BooleanSupplier sameGuest,Function<String,String> residentLocal) {
        String brief=brief(input);
        if(brief.isEmpty()||!sameGuest.getAsBoolean()) return null;
        String raw=residentLocal.apply(HtmlPageDraft.prompt(brief,"")
                + "\nEste es un ejercicio público o ficticio temporal. No solicites datos personales ni acciones.");
        if(!sameGuest.getAsBoolean()||raw==null) return null;
        try {
            // The parser constructs data in memory only. Do not pass its Draft to any owner export flow.
            String source=HtmlPageDraft.parse(raw).html;
            return sameGuest.getAsBoolean()?new Preview(source):null;
        } catch(IllegalArgumentException rejected) { return null; }
    }
}
