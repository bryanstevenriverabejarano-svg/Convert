package salve.core.reports;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** Bounded data-only layout; the model supplies text, not executable document code. */
public final class ReportTextLayout {
    public static final int MAX_CHARS = 24000, MAX_LINES = 1200;
    private ReportTextLayout() {}

    public static final class Line {
        public final String text;
        public final boolean heading, table;
        Line(String text, boolean heading, boolean table) {
            this.text=text; this.heading=heading; this.table=table;
        }
    }

    /** Text headings and simple pipe-delimited table rows; no HTML, formula or script execution. */
    public static List<Line> lines(String body, double width, ToDoubleFunction<String> measure) {
        if (body == null || body.trim().isEmpty() || body.length() > MAX_CHARS || width <= 0 || measure == null)
            throw new IllegalArgumentException("Informe vacío o fuera de límites");
        for (int i=0;i<body.length();i++) {
            char c=body.charAt(i);
            if (Character.isISOControl(c) && c!='\n' && c!='\r' && c!='\t')
                throw new IllegalArgumentException("Control no permitido en el informe");
        }
        List<Line> result = new ArrayList<>();
        boolean priorTable = false;
        for (String raw : body.replace("\r\n","\n").replace('\r','\n').split("\n",-1)) {
            String text=raw.trim();
            boolean table=text.startsWith("|") && text.endsWith("|") && text.length()>2;
            if (table && text.matches("[|:\\- ]+")) continue; // Markdown divider only, not data
            boolean heading=text.matches("#{1,6}\\s+.+") || (table && !priorTable);
            if (text.startsWith("#") && heading && !table) text=text.replaceFirst("^#{1,6}\\s+","");
            priorTable=table;
            if (text.isEmpty()) { add(result,new Line("",false,false)); continue; }
            String line="";
            for (String word : text.split("\\s+")) {
                String candidate=line.isEmpty()?word:line+" "+word;
                if (measure.applyAsDouble(candidate)<=width) { line=candidate; continue; }
                if (!line.isEmpty()) { add(result,new Line(line,heading,table)); line=""; }
                // Split long URL/token by Unicode code point, never clip or silently drop it.
                for (int offset=0;offset<word.length();) {
                    int next=word.offsetByCodePoints(offset,1);
                    String cp=word.substring(offset,next);
                    if (measure.applyAsDouble(cp)>width) throw new IllegalArgumentException("Carácter demasiado ancho");
                    if (!line.isEmpty() && measure.applyAsDouble(line+cp)>width) {
                        add(result,new Line(line,heading,table)); line="";
                    }
                    line+=cp;
                    offset=next;
                }
            }
            if (!line.isEmpty()) add(result,new Line(line,heading,table));
        }
        return result;
    }

    /** Literal source report: no Markdown syntax, trimming, collapsed whitespace or dropped rows.
     * Only line breaks and width wrapping affect placement. Unsupported control characters
     * cause the report to fail instead of silently changing the source. */
    public static List<Line> literalLines(String body,double width,ToDoubleFunction<String> measure) {
        if(body==null||body.trim().isEmpty()||body.length()>MAX_CHARS||width<=0||measure==null)
            throw new IllegalArgumentException("Informe vacío o fuera de límites");
        for(int i=0;i<body.length();) {
            int cp=body.codePointAt(i); i+=Character.charCount(cp);
            if((cp>=0xd800&&cp<=0xdfff)||(Character.isISOControl(cp)&&cp!='\n'&&cp!='\r'))
                throw new IllegalArgumentException("Control no permitido en el informe literal");
        }
        List<Line> result=new ArrayList<>();
        for(String raw:body.split("\\r\\n|\\r|\\n",-1)) {
            StringBuilder line=new StringBuilder();
            for(int i=0;i<raw.length();) {
                int next=raw.offsetByCodePoints(i,1);String cp=raw.substring(i,next);i=next;
                if(measure.applyAsDouble(cp)>width)throw new IllegalArgumentException("Carácter demasiado ancho");
                if(line.length()>0&&measure.applyAsDouble(line+cp)>width) {
                    add(result,new Line(line.toString(),false,false));line.setLength(0);
                }
                line.append(cp);
            }
            add(result,new Line(line.toString(),false,false));
        }
        return result;
    }

    private static void add(List<Line> lines,Line line) {
        if(lines.size()>=MAX_LINES) throw new IllegalArgumentException("Demasiadas líneas");
        lines.add(line);
    }
}
