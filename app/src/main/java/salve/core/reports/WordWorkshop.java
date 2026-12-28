package salve.core.reports;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.*;

/** Private, bounded Word workshop. Model text never grants authority or supplies paths. */
public final class WordWorkshop {
    private static final String DIRECTORY="word-workshop";
    private static final Pattern COMMAND=Pattern.compile("^(?:salve[ ,:]+)?(?:crea|genera|redacta|escribe|prepara|elabora|haz)(?:me)?\\s+(?:(?:un|una)\\s+)?(?:informe|reporte|documento|archivo)\\s+(?:en\\s+)?(?:word|docx)\\s*(?::\\s*|\\s+)(\\S.*)$", Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL);
    private static final Pattern FILE=Pattern.compile("informe-[a-f0-9]{12}\\.docx");
    private static final String DOC="word/document.xml";
    private static final Set<String> PARTS=new HashSet<>(Arrays.asList("[Content_Types].xml","_rels/.rels",DOC));
    public static final String MIME=WordReportDraft.MIME;
    private WordWorkshop() {}

    public static String brief(String input) {
        if(input==null||input.length()>12000) return "";
        Matcher m=COMMAND.matcher(input.trim());
        if(!m.matches()) return "";
        String b=m.group(1).trim();
        if(b.matches("(?is).*\\b(?:solo conversemos|no (?:crees|generes|guardes|elabores) (?:nada|un archivo|un informe))\\b.*")) return "";
        return b;
    }
    public static boolean listRequested(String input) {
        return input!=null&&input.trim().matches("(?iu)^(?:salve[ ,:]+)?(?:abre |muestra |muéstrame |muestrame |lista )?(?:mis |los )?archivos (?:word|docx)[.!]?$");
    }
    public enum Route { NONE, DENIED, VOICE, LIST, DRAFT }
    public static Route route(String input, boolean fictional, boolean authorized, boolean voice) {
        boolean list=listRequested(input);
        if(!list && brief(input).isEmpty()) return Route.NONE;
        if(fictional || !authorized) return Route.DENIED;
        if(voice)return Route.VOICE;
        return list?Route.LIST:Route.DRAFT;
    }
    public static String literal(String brief) {
        Matcher m=Pattern.compile("(?is)^(?:con este texto|texto literal)\\s*:\\s*(\\S.*)$").matcher(brief);
        return m.matches()?m.group(1):null;
    }
    public static String prompt(String brief,String feedback) {
        return "Redacta un borrador de informe Word. Solo puedes usar los datos expresos del encargo, sin memoria ni referencias inventadas. "
                +"Distingue hechos facilitados, inferencias y desconocidos. No consultes fuentes, no ejecutes comandos ni incluyas datos nuevos como hechos. "
                +"Si faltan datos, indícalo expresamente. Responde con TITULO: [título] en la primera línea, "
                +"CONTENIDO: en la segunda, y texto con párrafos y encabezados # o ##. Sin bloques de código. "
                +"Encargo literal: «"+brief+"»."
                +(feedback.isEmpty()?"":"\nCorrige la estructura del borrador.");
    }
    public static final class Draft {
        public final String id, filename, preview;
        private final WordReportDraft renderer;
        private Draft(String source) {
            renderer=WordReportDraft.draft(source);
            id=UUID.randomUUID().toString().replace("-","").substring(0,12);
            filename="informe-"+id+".docx";
            preview=renderer.preview();
        }
    }
    public static Draft exact(String source) {
        if(source==null||source.isEmpty()) throw new IllegalArgumentException("empty");
        return new Draft(source);
    }
    public static Draft model(String output) {
        if(output==null||output.length()>15000) throw new IllegalArgumentException("size");
        Matcher m=Pattern.compile("(?s)^TITULO:[ ]*([^\\r\\n]+)\\r?\\nCONTENIDO:[ ]*\\r?\\n(\\S.*)$").matcher(output.trim());
        if(!m.matches()||m.group(1).length()>120||m.group(2).length()>12000) throw new IllegalArgumentException("structure");
        return new Draft("# "+m.group(1).trim()+"\n\nBorrador redactado por el modelo a partir del encargo. No constituye verificación externa de los hechos.\n\n"+m.group(2));
    }
    private static final PrivateOfficeStore<String> STORE=new PrivateOfficeStore<>(DIRECTORY,FILE,WordWorkshop::verifiedText);
    public static final class Receipt {
        public final String filename,sha256;
        public final int bytes;
        private final PrivateOfficeStore.Receipt raw;
        private Receipt(PrivateOfficeStore.Receipt raw){this.raw=raw;filename=raw.filename;sha256=raw.sha256;bytes=raw.bytes;}
    }
    // Only the renderer's exact inert XML grammar is accepted, without invoking an XML parser,
    // resolving entities, accessing networks or interpreting arbitrary OOXML.
    private static String verifiedText(Path path)throws IOException {
        Map<String,String> p=PrivateOfficeStore.parts(path,PARTS);
        String doc=p.get(DOC);
        String prefix=WordReportDraft.XML+"<w:document xmlns:w=\""+WordReportDraft.W+"\"><w:body>";
        String suffix=WordReportDraft.SECTION+"</w:body></w:document>";
        if(!doc.startsWith(prefix)||!doc.endsWith(suffix)||!p.get("[Content_Types].xml").equals(WordReportDraft.typesXml())||!p.get("_rels/.rels").equals(WordReportDraft.relsXml()))throw new IOException("unknown XML");
        String para="<w:p><w:r>", end="</w:r></w:p>", start="<w:t xml:space=\"preserve\">", stop="</w:t>";
        int pos=prefix.length(), limit=doc.length()-suffix.length();
        StringBuilder preview=new StringBuilder();int lines=0;
        while(pos<limit) {
            if(++lines>600||!doc.startsWith(para,pos))throw new IOException("paragraph");
            if(lines>1)preview.append('\n');
            pos+=para.length();
            if(doc.startsWith(WordReportDraft.HEADING,pos)){pos+=WordReportDraft.HEADING.length();preview.append("# ");}
            while(true){
                if(!doc.startsWith(start,pos))throw new IOException("text");
                pos+=start.length();int j=doc.indexOf(stop,pos);
                if(j<0||j>limit)throw new IOException("text end");
                String escaped=doc.substring(pos,j);
                // Recognise the renderer's four entities in a single pass.
                for(int k=0;k<escaped.length();) {
                    char c=escaped.charAt(k);
                    if(c=='<')throw new IOException("markup");
                    if(c!='&'){preview.append(c);k++;continue;}
                    if(escaped.startsWith("&amp;",k)){preview.append('&');k+=5;}
                    else if(escaped.startsWith("&lt;",k)){preview.append('<');k+=4;}
                    else if(escaped.startsWith("&gt;",k)){preview.append('>');k+=4;}
                    else if(escaped.startsWith("&#13;",k)){preview.append('\r');k+=5;}
                    else throw new IOException("entity");
                }
                if(preview.length()>24000)throw new IOException("text limit");
                pos=j+stop.length();
                if(doc.startsWith("<w:tab/>",pos)){pos+=8;preview.append('\t');continue;}
                break;
            }
            if(!doc.startsWith(end,pos))throw new IOException("paragraph end");
            pos+=end.length();
        }
        if(pos!=limit||lines==0)throw new IOException("body");
        try {WordReportDraft.draft(preview.toString());}catch(IllegalArgumentException e){throw new IOException("invalid text",e);}
        return preview.toString();
    }
    public static Receipt write(File files,Draft draft,BooleanSupplier authorized)throws IOException {
        if(!authorized.getAsBoolean())throw new IOException("authorization");
        byte[] bytes=draft.renderer.renderConfirmed(true);
        return new Receipt(STORE.write(files,draft.filename,bytes,draft.preview.replace("\r\n","\n").replaceAll("(?m)^## ","# "),authorized));
    }
    public static File verifiedFile(File files,Receipt r)throws IOException{return STORE.verifiedFile(files,r==null?null:r.raw);}
    public static String read(File files,Receipt r)throws IOException{return STORE.read(files,r==null?null:r.raw);}
    public static Receipt restore(File files,String name,String sha,int bytes)throws IOException{return new Receipt(STORE.restore(files,name,sha,bytes));}
    public static List<Receipt> list(File files)throws IOException{
        List<Receipt> result=new ArrayList<>();for(PrivateOfficeStore.Receipt r:STORE.list(files))result.add(new Receipt(r));
        return Collections.unmodifiableList(result);
    }
}
