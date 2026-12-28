package salve.core.conversation;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.identity.SessionIdentity;

/** In-memory public/synthetic practice only. No path, token, export receipt or writer. */
public final class HtmlGuestPreview {
    private static final Pattern REQUEST=Pattern.compile(
            "^(?:salve[ ,:]+)?(?:ensaya|practica)\\s+(?:(?:una\\s+)?p[aá]gina\\s+(?:en\\s+)?html|html)"
            + "\\s+sin\\s+guardar\\b.*$",
            Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL);
    private static final Pattern COMMAND=Pattern.compile(
            "^(?:salve[ ,:]+)?(?:ensaya|practica)\\s+(?:(?:una\\s+)?p[aá]gina\\s+(?:en\\s+)?html|html)"
            + "\\s+sin\\s+guardar\\s*:\\s*(?:tema|ejemplo)\\s+(?:p[uú]blico|ficticio|sint[eé]tico)\\s*:\\s*(\\S.*)$",
            Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL);
    private static final Pattern NATURAL=Pattern.compile(
            "^(?:salve[ ,:]+)?(?:crea|genera|haz|prepara|muestra|mu[eé]stra|diseñ[aá])(?:me)?\\s+(?:(?:una|la)\\s+)?"
            + "vista\\s+previa\\s+(?:(?:temporal|provisional)\\s+)?(?:en\\s+)?html\\b(.*)$",
            Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL);
    private static final Pattern TEMPORARY=Pattern.compile("\\b(?:temporal|provisional|sin\\s+guardar|sin\\s+archivo|no\\s+guardes|no\\s+guardar)\\b");
    private static final Pattern PRIVATE=Pattern.compile(
            "\\b(?:mis recuerdos|tus recuerdos|mi familia|sus recuerdos|mi perfil|mis archivos|mis fotos|datos privados|"
            + "datos personales|mi cuenta|mis cuentas|mis contactos|mis correos|mi direccion|contrasena|credenciales?|token|pcloud|clave de acceso|lee mi|busca mis|identifica a bryan)\\b"
            + "|(?:https?|file|content)://|\\.\\./|[a-z]:\\\\");
    private static final Pattern SIDE_EFFECT=Pattern.compile("\\b(?:guarda(?:lo|la)?|archiva(?:lo|la)?|publica(?:lo|la)?|sube(?:lo|la)?|descarga(?:lo|la)?|envia(?:lo|la)?|exporta(?:lo|la)?|busca en internet|consulta la web|ejecuta(?:lo|la)?)\\b");
    private static final Pattern BODY=Pattern.compile("(?is)<body\\s*>(.*?)</body\\s*>");
    private static final Pattern STRUCTURAL=Pattern.compile("(?is)<\\s*(?:!doctype|/?(?:html|head|body|title|meta))\\b");
    private HtmlGuestPreview() { }

    private static String folded(String input) {
        return Normalizer.normalize(input,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
    }
    /** Intercept explicit temporary intent, including invalid or contradictory briefs, before generic routing. */
    public static boolean requested(String input) {
        if(input==null)return false;
        String t=input.trim();
        return REQUEST.matcher(t).matches()||(NATURAL.matcher(t).matches()&&TEMPORARY.matcher(folded(t)).find());
    }

    public static String brief(String input) {
        if(input==null||input.length()>500)return "";
        String t=input.trim(),brief;
        Matcher legacy=COMMAND.matcher(t);
        if(legacy.matches())brief=legacy.group(1).trim();
        else {
            Matcher natural=NATURAL.matcher(t);
            if(!natural.matches()||!TEMPORARY.matcher(folded(t)).find())return "";
            brief=natural.group(1).trim().replaceFirst("(?iu)^(?:temporal|provisional)\\b[\\s,:-]*","").replaceFirst("^[\\s,:-]+","");
        }
        String normalized=folded(brief);
        // Negative instructions 'sin guardar/ejecutar' are allowed; contradictory affirmative
        // actions, URLs and requests for private material are not passed to any model.
        String sideEffects=normalized.replaceAll("\\b(?:sin|no)\\s+(?:guardar|guardes|ejecutar|ejecutes|publicar|publiques|descargar|descargues|subir|subas|enviar|envies|exportar|exportes)\\b","");
        if(brief.isEmpty()||brief.length()>400||PRIVATE.matcher(normalized).find()||SIDE_EFFECT.matcher(sideEffects).find()
                || normalized.matches("(?s).*\\b(?:solo conversemos|no generes nada|no crees nada)\\b.*"))return "";
        // A temporary instruction alone is not a topic.
        if(normalized.matches("(?s)^(?:(?:sin|no)\\s+(?:guardar|guardes)(?:\\s+archivo)?|sin\\s+archivo|temporal|provisional)[.! ]*$"))return "";
        return brief;
    }

    /** Ephemeral UI continuity for distinct verified-owner or declared-guest routes.
     * This object cannot be used as evidence for private access, exports, or memory. */
    public static final class Scope {
        public enum Kind { VERIFIED_OWNER, DECLARED_GUEST }
        public final Kind kind;
        private final long stamp;
        private Scope(Kind kind,long stamp){this.kind=kind;this.stamp=stamp;}
        public static Scope capture(SessionIdentity identity,long now){
            if(identity==null)return null;
            long owner=identity.memoryVerificationStamp(now);
            if(owner>0)return new Scope(Kind.VERIFIED_OWNER,owner);
            long guest=identity.guestPreviewStamp();
            return guest>0?new Scope(Kind.DECLARED_GUEST,guest):null;
        }
        public boolean current(SessionIdentity identity,long now){
            if(identity==null)return false;
            return kind==Kind.VERIFIED_OWNER?identity.memoryVerificationStamp(now)==stamp:
                    identity.matchesGuestPreview(stamp);
        }
    }

    /** Deliberately not HtmlPageDraft.Draft/Receipt; no filename/hash or pending export identity. */
    public static final class Preview {
        public final String source;
        private Preview(String source) { this.source=source; }
        /** Only validated body markup is passed to the native, non-web display. */
        public String bodyMarkup() {
            Matcher body=BODY.matcher(source);
            return body.find()?body.group(1):"";
        }
    }

    private static String validatedSource(String raw) {
        try{return HtmlPageDraft.parse(raw).html;}
        catch(IllegalArgumentException notDocument){
            String fragment=raw.trim();
            if(fragment.startsWith("```html\n")&&fragment.endsWith("```"))fragment=fragment.substring(8,fragment.length()-3).trim();
            // The model sometimes returns a valid h1/p fragment instead of html/head/body.
            // Add only structural metadata; content and tags must still pass the same validator.
            // Never repair a malformed full document, drop active tags, or swallow prose.
            if(!fragment.startsWith("<")||!fragment.endsWith(">")||STRUCTURAL.matcher(fragment).find())throw notDocument;
            return HtmlPageDraft.parse("<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\">"
                    +"<title>Vista previa temporal</title></head><body>"+fragment+"</body></html>").html;
        }
    }

    /** The caller supplies ONLY a resident public-model adapter, never a generic agent/tool loop. */
    public static Preview propose(String input,BooleanSupplier sameScope,Function<String,String> residentLocal) {
        String brief=brief(input);
        if(brief.isEmpty()||!sameScope.getAsBoolean())return null;
        String raw=residentLocal.apply(HtmlPageDraft.prompt(brief,"")
                + "\nEste es un ejercicio público o ficticio temporal. No solicites datos personales ni acciones.");
        if(!sameScope.getAsBoolean()||raw==null)return null;
        try {
            // The parse is in memory only. Do not pass its Draft to any owner export flow.
            String source=validatedSource(raw);
            return sameScope.getAsBoolean()?new Preview(source):null;
        }catch(IllegalArgumentException rejected){return null;}
    }
}
