package salve.core.reports;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.*;

/** Constrained single-sheet workbook. Every cell is a literal value, not a formula or link. */
public final class ExcelWorkshop {
    private static final String DIRECTORY="excel-workshop";
    private static final Pattern FILE=Pattern.compile("tabla-[a-f0-9]{12}\\.xlsx");
    private static final Pattern COMMAND=Pattern.compile("^(?:salve[ ,:]+)?(?:crea|genera|redacta|escribe|prepara|elabora|haz)(?:me)?\\s+(?:(?:un|una)\\s+)?(?:(?:informe|reporte|documento|archivo|tabla|hoja de c[aá]lculo)\\s+(?:en\\s+)?)?(?:excel|xlsx)\\s*(?::\\s*|\\s+)(\\S.*)$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE|Pattern.DOTALL);
    private static final String SHEET="xl/worksheets/sheet1.xml";
    public static final String MIME=ExcelReportDraft.MIME;
    private static final PrivateOfficeStore<List<List<String>>> STORE=new PrivateOfficeStore<>(DIRECTORY,FILE,ExcelWorkshop::verifiedRows);
    private ExcelWorkshop() {}

    public static String brief(String input) {
        if(input==null||input.length()>12000)return "";
        Matcher m=COMMAND.matcher(input.trim());
        if(!m.matches())return "";
        String b=m.group(1).trim();
        if(b.matches("(?is).*\\b(?:solo conversemos|no (?:crees|generes|guardes|elabores) (?:nada|un archivo|una tabla|un informe))\\b.*"))return "";
        return b;
    }
    public static boolean listRequested(String input) {
        return input!=null&&input.trim().matches("(?iu)^(?:salve[ ,:]+)?(?:abre |muestra |muéstrame |muestrame |lista )?(?:mis |los )?archivos (?:excel|xlsx)[.!]?$");
    }
    public static WordWorkshop.Route route(String input,boolean fictional,boolean authorized,boolean voice) {
        boolean list=listRequested(input);
        if(!list&&brief(input).isEmpty())return WordWorkshop.Route.NONE;
        if(fictional||!authorized)return WordWorkshop.Route.DENIED;
        if(voice)return WordWorkshop.Route.VOICE;
        return list?WordWorkshop.Route.LIST:WordWorkshop.Route.DRAFT;
    }
    public static String literal(String brief) {
        Matcher m=Pattern.compile("(?is)^(?:con esta tabla|tabla literal|con estos datos literales)\\s*:\\s*(\\S.*)$").matcher(brief);
        return m.matches()?m.group(1):null;
    }
    public static String prompt(String brief,String feedback) {
        return "Prepara una única tabla de Excel con encabezados a partir de este encargo. "
                +"Solo datos facilitados explícitamente; ninguna fuente, memoria, cálculo o referencia inventada. "
                +"Conserva valores, unidades y cantidades. Para datos que falten deja la celda vacía o escribe Desconocido. "
                +"No ejecutes comandos ni fórmulas. Devuelve únicamente TABLA: en la primera línea y después filas de texto separadas por salto de línea, "
                +"con campos separados por ;. Mismo número de columnas en todas las filas; "
                +"si un campo tiene ;, salto de línea o comillas, enciérralo entre comillas dobles y duplica las comillas internas. "
                +"No uses markdown, código ni comentarios. Encargo: «"+brief+"»."
                +(feedback.isEmpty()?"":"\nCorrige la estructura de la tabla.");
    }

    /** Bounded semicolon-separated values; quotes are decoded, not evaluated. Empty cells survive. */
    static List<List<String>> csv(String text) {
        if(text==null||text.isEmpty()||text.length()>100000)throw new IllegalArgumentException("size");
        List<List<String>> rows=new ArrayList<>();List<String> row=new ArrayList<>();StringBuilder cell=new StringBuilder();
        boolean quoted=false,afterQuote=false,started=false;
        for(int i=0;i<text.length();i++){
            char ch=text.charAt(i);
            if(quoted){
                if(ch=='"'){
                    if(i+1<text.length()&&text.charAt(i+1)=='"'){cell.append('"');i++;}
                    else{quoted=false;afterQuote=true;}
                }else cell.append(ch);
                continue;
            }
            if(ch==';'||ch=='\n'||ch=='\r'){
                row.add(cell.toString());cell.setLength(0);started=false;afterQuote=false;
                if(row.size()>26)throw new IllegalArgumentException("columns");
                if(ch!=';'){
                    if(ch=='\r'&&i+1<text.length()&&text.charAt(i+1)=='\n')i++;
                    rows.add(row);row=new ArrayList<>();
                    if(rows.size()>500)throw new IllegalArgumentException("rows");
                }
            }else if(afterQuote)throw new IllegalArgumentException("quoted field");
            else if(ch=='"'){
                if(started||cell.length()>0)throw new IllegalArgumentException("quote position");
                quoted=true;started=true;
            }else{cell.append(ch);started=true;}
        }
        if(quoted)throw new IllegalArgumentException("unclosed quote");
        if(started||afterQuote||!row.isEmpty()||cell.length()>0) {row.add(cell.toString());rows.add(row);}
        return checked(rows);
    }
    private static List<List<String>> checked(List<List<String>> rows) {
        // Reuse the limits, XML legality and immutable copy of the #635 renderer.
        List<List<String>> copy=ExcelReportDraft.draft(rows).preview();
        int width=copy.get(0).size();boolean value=false;
        for(List<String> row:copy){
            if(row.size()!=width)throw new IllegalArgumentException("unequal columns");
            for(String cell:row)if(!cell.trim().isEmpty())value=true;
        }
        if(!value)throw new IllegalArgumentException("empty table");
        return copy;
    }
    static String preview(List<List<String>> rows) {
        StringBuilder text=new StringBuilder();
        text.append(rows.size()).append(" filas × ").append(rows.get(0).size()).append(" columnas. Todas las celdas son valores de texto literal.\n\n");
        for(int r=0;r<rows.size();r++){
            text.append("Fila ").append(r+1).append("\n");
            for(int c=0;c<rows.get(r).size();c++){
                String value=rows.get(r).get(c);
                text.append((char)('A'+c)).append(r+1).append(": ")
                    .append(value.isEmpty()?"[vacía]":"\""+value.replace("\\","\\\\").replace("\"","\\\"").replace("\r","\\r").replace("\n","\\n").replace("\t","\\t")+"\"")
                    .append("\n");
            }
            text.append("\n");
        }
        return text.toString();
    }
    public static final class Draft {
        public final String id,filename,preview;
        public final List<List<String>> rows;
        private final ExcelReportDraft renderer;
        private Draft(List<List<String>> input,boolean model){
            rows=checked(input);renderer=ExcelReportDraft.draft(rows);
            id=UUID.randomUUID().toString().replace("-","").substring(0,12);
            filename="tabla-"+id+".xlsx";
            preview=(model?"Borrador redactado por el modelo, no verificado externamente. Revisa cada celda.\n\n":"")+preview(rows);
        }
    }
    public static Draft exact(String csv){return new Draft(csv(csv),false);}
    public static Draft model(String output){
        if(output==null||output.length()>15000)throw new IllegalArgumentException("size");
        Matcher m=Pattern.compile("(?s)^TABLA:[ ]*\\r?\\n(.+)$").matcher(output.trim());
        if(!m.matches())throw new IllegalArgumentException("structure");
        return new Draft(csv(m.group(1)),true);
    }
    public static final class Receipt {
        public final String filename,sha256;
        public final int bytes;
        private final PrivateOfficeStore.Receipt raw;
        private Receipt(PrivateOfficeStore.Receipt raw){this.raw=raw;filename=raw.filename;sha256=raw.sha256;bytes=raw.bytes;}
    }
    private static String unescape(String escaped)throws IOException {
        StringBuilder value=new StringBuilder();
        for(int k=0;k<escaped.length();){
            char c=escaped.charAt(k);
            if(c=='<')throw new IOException("markup");
            if(c!='&'){value.append(c);k++;continue;}
            if(escaped.startsWith("&amp;",k)){value.append('&');k+=5;}
            else if(escaped.startsWith("&lt;",k)){value.append('<');k+=4;}
            else if(escaped.startsWith("&gt;",k)){value.append('>');k+=4;}
            else if(escaped.startsWith("&#13;",k)){value.append('\r');k+=5;}
            else throw new IOException("entity");
        }
        return value.toString();
    }
    private static List<List<String>> verifiedRows(Path file)throws IOException{
        Map<String,String> fixed=ExcelReportDraft.fixedParts();Set<String> names=new HashSet<>(fixed.keySet());names.add(SHEET);
        Map<String,String> parts=PrivateOfficeStore.parts(file,names);
        for(Map.Entry<String,String> expected:fixed.entrySet())if(!expected.getValue().equals(parts.get(expected.getKey())))throw new IOException("unexpected OOXML part");
        String sheet=parts.get(SHEET),prefix=ExcelReportDraft.XML+"<worksheet xmlns=\""+ExcelReportDraft.S+"\"><sheetData>",suffix="</sheetData></worksheet>";
        if(!sheet.startsWith(prefix)||!sheet.endsWith(suffix))throw new IOException("worksheet");
        int pos=prefix.length(),limit=sheet.length()-suffix.length();
        List<List<String>> rows=new ArrayList<>();
        while(pos<limit){
            int r=rows.size()+1;if(r>500)throw new IOException("rows");
            String rowStart="<row r=\""+r+"\">";
            if(!sheet.startsWith(rowStart,pos))throw new IOException("row order");
            pos+=rowStart.length();
            List<String> row=new ArrayList<>();
            while(!sheet.startsWith("</row>",pos)){
                int c=row.size();if(c>=26)throw new IOException("columns");
                String start="<c r=\""+(char)('A'+c)+r+"\" t=\"inlineStr\"><is><t xml:space=\"preserve\">",end="</t></is></c>";
                if(!sheet.startsWith(start,pos))throw new IOException("cell address or type");
                pos+=start.length();int j=sheet.indexOf(end,pos);
                if(j<0||j>limit)throw new IOException("cell end");
                String value=unescape(sheet.substring(pos,j));if(value.length()>2000)throw new IOException("cell size");
                row.add(value);pos=j+end.length();
            }
            rows.add(row);pos+="</row>".length();
        }
        if(pos!=limit)throw new IOException("sheet end");
        try{return checked(rows);}catch(IllegalArgumentException invalid){throw new IOException("sheet values",invalid);}
    }
    public static Receipt write(File files,Draft draft,BooleanSupplier authorized)throws IOException{
        if(!authorized.getAsBoolean())throw new IOException("authorization");
        byte[] bytes=draft.renderer.renderConfirmed(true);
        return new Receipt(STORE.write(files,draft.filename,bytes,draft.rows,authorized));
    }
    public static File verifiedFile(File files,Receipt r)throws IOException{return STORE.verifiedFile(files,r==null?null:r.raw);}
    public static List<List<String>> read(File files,Receipt r)throws IOException{return STORE.read(files,r==null?null:r.raw);}
    public static String readPreview(File files,Receipt r)throws IOException{return preview(read(files,r));}
    public static Receipt restore(File files,String name,String sha,int bytes)throws IOException{return new Receipt(STORE.restore(files,name,sha,bytes));}
    public static List<Receipt> list(File files)throws IOException{
        List<Receipt> result=new ArrayList<>();for(PrivateOfficeStore.Receipt r:STORE.list(files))result.add(new Receipt(r));
        return Collections.unmodifiableList(result);
    }
}
