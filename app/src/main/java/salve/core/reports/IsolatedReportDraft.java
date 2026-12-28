package salve.core.reports;

import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

/** A deliberately narrow PDF scope. The body is supplied by the user, never inferred.
 * The first source delimiter is decisive; nothing beyond it is a command or a source of authority. */
public final class IsolatedReportDraft {
    private static final int MAX_REQUEST=3000,MAX_DATA=1800;
    private static final String CONTEXT="(?:recuerdos(?:\\s+personales)?|historial(?:\\s+del\\s+chat)?|memoria(?:\\s+personal)?|pcloud|nube)";
    private static final Pattern SCOPE=Pattern.compile("(?iu)\\b(?:"
            +"(?:usa|utiliza|emplea|incluye|trabaja con|b[aá]sate en)\\s+(?:s[oó]lo|[uú]nicamente|exclusivamente)\\s+"
            +"(?:(?:estos|esas|esos|estas|los|las)\\s+)?(?:datos|texto|contenido|material|hechos|informaci[oó]n)"
            +"|(?:s[oó]lo|[uú]nicamente|exclusivamente)\\s+(?:estos|esas|esos|estas)\\s+(?:datos|texto|contenido|material|hechos|informaci[oó]n)"
            +"|sin\\s+(?:(?:usar|consultar|leer|buscar|recuperar)\\s+)?(?:(?:mis|tus|el|la)\\s+)?"+CONTEXT
            +"|no\\s+(?:uses|consultes|leas|busques|recuperes)\\s+(?:(?:mis|tus|el|la)\\s+)?"+CONTEXT+")\\b");
    private static final Pattern PDF=Pattern.compile("(?iu)^\\s*[¿¡]?\\s*(?:(?:salve|por favor)[,:]?\\s+)*"
            +"(?:(?:(?:quiero|necesito|te pido|me gustar[ií]a) que\\s+)?"
            +"(?:crea|crees|haz|hagas|genera|generes|prepara|prepares|elabora|elabores|redacta|redactes|escribe|escribas|exporta|exportes|guarda|guardes|convierte|conviertas)(?:me)?"
            +"|(?:puedes|podr[ií]as|podr[aá]s)\\s+(?:crear|hacer|generar|preparar|elaborar|redactar|escribir|exportar|guardar|convertir)(?:me)?)\\s+"
            +"(?:(?:un|el|este)\\s+)?(?:pdf\\b|(?:informe|reporte)\\s+(?:(?:en\\s+(?:formato\\s+)?)?pdf\\b|[^.!;:]{1,60}\\s+en\\s+pdf\\b))");
    private static final Pattern OTHER=Pattern.compile("(?iu)\\b(?:(?:y|o|tambi[eé]n)\\s+(?:(?:en|un)\\s+)?"
            +"|(?:informe|reporte)\\s+(?:en\\s+(?:formato\\s+)?)?)(?:html|word|docx|excel|xlsx|hoja de c[aá]lculo)\\b");
    private IsolatedReportDraft() {}

    private static int sourceColon(String input) {
        int colon=input.indexOf(':');
        if(colon>=0&&input.substring(0,colon).trim().equalsIgnoreCase("salve"))colon=input.indexOf(':',colon+1);
        return colon;
    }
    public static String intentHeader(String input) {
        if(input==null)return "";
        int colon=sourceColon(input);
        return (colon>=0?input.substring(0,colon):input).trim();
    }
    /** Recognize malformed scoped PDF requests too, so no ambiguity falls through to ordinary
     * PDF or to command/memory dispatch. A trailing scope is never accepted as a delimiter. */
    public static boolean listRequested(String input) {
        return input!=null&&input.trim().matches("(?iu)^(?:salve[,:]?\\s+)?(?:muestra|mu[eé]strame|abre|lista|ens[eé]ñame)\\s+(?:mis|los)\\s+(?:informes\\s+)?pdfs?\\s+de datos aportados[.!?]?$");
    }
    public static boolean handles(String input){return listRequested(input)||routed(input);}
    public static boolean routed(String input) {
        if(input==null)return false;
        String header=intentHeader(input);
        if(!PDF.matcher(header).find()||!SelfReport.requested(header))return false;
        if(SCOPE.matcher(header).find())return true;
        int colon=sourceColon(input);
        return colon>=0&&ambiguousTrailingScope(input.substring(colon+1));
    }
    private static boolean ambiguousTrailingScope(String data) {
        Matcher scope=SCOPE.matcher(data);
        while(scope.find()) {
            int before=scope.start()-1;
            while(before>=0&&Character.isWhitespace(data.charAt(before)))before--;
            if(before>=0&&".;!?".indexOf(data.charAt(before))<0)continue;
            // Do not turn a quoted phrase into a directive even in a malformed legacy request.
            boolean quoted=false;int guillemets=0;
            for(int i=0;i<scope.start();i++) {
                char c=data.charAt(i);
                if(c=='"')quoted=!quoted;
                else if(c=='«')guillemets++;
                else if(c=='»'&&guillemets>0)guillemets--;
            }
            if(!quoted&&guillemets==0)return true;
        }
        return false;
    }
    public static Request parse(String input) {
        if(!routed(input))return null;
        if(input.length()>MAX_REQUEST)throw new IllegalArgumentException("La petición excede el límite. Divide los datos.");
        String header=intentHeader(input);
        if(OTHER.matcher(header).find())throw new IllegalArgumentException("Pide únicamente el formato PDF en este turno.");
        int colon=sourceColon(input);
        if(colon<0||!SCOPE.matcher(header).find())throw missing();
        // One optional separating blank or line break belongs to the delimiter.
        // Every remaining code point, including trailing and leading whitespace, is literal source.
        int start=colon+1;
        if(input.startsWith("\r\n",start))start+=2;
        else if(start<input.length()&&(input.charAt(start)==' '||input.charAt(start)=='\n'||input.charAt(start)=='\r'))start++;
        String source=input.substring(start);
        if(source.trim().isEmpty()||!source.matches("(?s).*[\\p{L}\\p{N}].*")
                ||source.trim().matches("(?iu)^(?:nada|sin datos|lo anterior|esos datos|datos anteriores)[.!?\\s]*$"))
            throw missing();
        if(source.length()>MAX_DATA)throw new IllegalArgumentException("El bloque de datos excede el límite. No se recortará.");
        // Restrict unsupported control characters; do not silently normalize a tab or malformed UTF-16.
        for(int i=0;i<source.length();) {
            int cp=source.codePointAt(i); i+=Character.charCount(cp);
            if((cp>=0xd800&&cp<=0xdfff)||(Character.isISOControl(cp)&&cp!='\n'&&cp!='\r'))
                throw new IllegalArgumentException("El bloque contiene caracteres de control no representables. No se modificará.");
        }
        return new Request(source);
    }
    private static IllegalArgumentException missing() {
        return new IllegalArgumentException("Escribe «Crea un PDF. Usa solo estos datos: [datos]». El alcance debe ir antes de los datos. No se consultarán recuerdos.");
    }
    public static final class Request {
        public final String provided;
        private Request(String provided){this.provided=provided;}
        public Draft draft() { return new Draft(provided); }
    }
    public static final class Draft {
        public final String id,body;
        private Draft(String source) {
            id=UUID.randomUUID().toString();
            body="INFORME DE DATOS APORTADOS\nAlcance: texto suministrado en este mensaje, no verificado externamente. "
                    +"No se añaden conclusiones, fuentes ni datos por inferencia.\n\nDATOS APORTADOS\n"+source;
        }
    }
}
