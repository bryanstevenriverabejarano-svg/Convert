package salve.sketch;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** An explicit request to display a particular stored motif, not a request to create it. */
public final class RepertoireDisplayRequest {
    private static final Pattern SHOW = Pattern.compile(
            "\\b(?:ensename|muestrame|mostrame|quiero ver|puedo ver|puedes mostrarme|podrias mostrarme|puedes ensenarme|podrias ensenarme) (.{1,100}?)"
            + " (?:de (?:tu|tus|el) repertorio|de tus dibujos (?:guardados|aprendidos)|que (?:ya )?tienes (?:guardado|guardada|en tu repertorio))\\b");
    /** Unambiguous named drawing, not "show your repertoire", not "last drawing". */
    private static final Pattern NAMED=Pattern.compile(
            "^(?:por favor )?(?:ensename|muestrame|mostrame|quiero ver|puedo ver|puedes mostrarme|podrias mostrarme|puedes ensenarme|podrias ensenarme) "
            +"(?:(?:el|un|tu) )?(?:dibujo|boceto) (?:de |del |llamado |titulado )?(.{1,100})$");
    private static final Pattern NON_NAME=Pattern.compile(
            "^(?:anterior|ultimo|reciente|guardado|importante|favorito|mejor|primero|que (?:hiciste|dibujaste)|de la escena|de una escena)(?:\\b.*)?$");
    private static final Pattern OTHER_ACTION = Pattern.compile(
            "\\b(?:y|luego|despues|tambien) (?:busca|crea|dibuja|mejora|inventa|rehaz|redibuja)\\b");
    private static final Pattern NEGATED_SHOW = Pattern.compile("\\b(?:no|nunca)\\s*$");
    private RepertoireDisplayRequest() {}

    /** Null denotes no explicit stored-motif request; a nonempty string is the complete target. */
    public static String subject(String input) {
        String text=SketchLibrary.normalize(DrawingRequestText.command(input));
        if(text.length()>400)return null;
        Matcher m=SHOW.matcher(text);
        String requested;
        if(m.find()){
            if(NEGATED_SHOW.matcher(text.substring(0,m.start())).find()||OTHER_ACTION.matcher(text.substring(m.end())).find())return null;
            requested=m.group(1);
        }else{
            // A standalone named command may include explicit no-search/no-create constraints.
            String command=text.replaceFirst(" (?:sin buscar(?: ni crear otro)?|sin crear otro|por favor)$","").trim();
            Matcher named=NAMED.matcher(command);
            if(!named.matches()||OTHER_ACTION.matcher(command).find())return null;
            requested=named.group(1);
            if(NON_NAME.matcher(requested).matches())return null;
        }
        String subject=requested.replaceFirst("^(?:un|una|el|la|los|las|unos|unas|tu|tus) ","").trim();
        if(subject.isEmpty()||subject.equals("dibujo")||subject.equals("dibujos"))return null;
        return subject.replaceFirst("^(?:dibujo|boceto) (?:de|del) ","")
                .replaceFirst("^(?:un|una|el|la) ","");
    }

    /** The complete phrase must resolve, never a partial mention of another motif.
     * Permit only a generic simplicity adjective if the exact phrase is absent. */
    public static SketchLibrary.Motif resolve(String subject, SketchLibrary library) {
        if(subject==null||library==null)return null;
        String s=SketchLibrary.normalize(subject);
        SketchLibrary.Motif exact=library.find(s);
        if(exact!=null)return exact;
        String simple=s.replaceFirst(" (?:sencill[oa]|simple)$","");
        return simple.equals(s)?null:library.find(simple);
    }
}
