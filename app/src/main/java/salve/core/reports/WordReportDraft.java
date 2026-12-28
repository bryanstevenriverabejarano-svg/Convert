package salve.core.reports;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Pure format renderer; no UI, tool registration, I/O to storage, or automatic export. */
final class WordReportDraft {
    static final String MIME="application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    static final String EXTENSION=".docx";
    static final String W="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    static final String HEADING="<w:rPr><w:b/><w:sz w:val=\"32\"/></w:rPr>";
    static final String SECTION="<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/></w:sectPr>";
    private final String source;
    private WordReportDraft(String source) { this.source=source; }
    static WordReportDraft draft(String source) {
        if(source==null||source.trim().isEmpty()||source.length()>24000||source.split("\\r?\\n",-1).length>600) throw new IllegalArgumentException("report limits");
        text(source); return new WordReportDraft(source);
    }
    String preview() { return source; }
    // Only call from an explicit confirmation of this exact draft, not from model output.
    byte[] renderConfirmed(boolean confirmed) throws IOException {
        if(!confirmed) throw new IllegalStateException("export not confirmed");
        StringBuilder body=new StringBuilder();
        for(String line:source.split("\\r?\\n",-1)) {
            boolean heading=line.startsWith("# ")||line.startsWith("## ");
            String value=heading?line.substring(line.indexOf(' ')+1):line;
            body.append("<w:p><w:r>");
            if(heading) body.append(HEADING);
            // Split tabs into actual text tabs, never fields, links, or executable instructions.
            String[] chunks=value.split("\\t",-1);
            for(int i=0;i<chunks.length;i++) {
                if(i>0) body.append("<w:tab/>");
                body.append("<w:t xml:space=\"preserve\">").append(text(chunks[i])).append("</w:t>");
            }
            body.append("</w:r></w:p>");
        }
        body.append(SECTION);
        Map<String,String> parts=new LinkedHashMap<>();
        parts.put("[Content_Types].xml",typesXml());
        parts.put("_rels/.rels",relsXml());
        parts.put("word/document.xml",XML+"<w:document xmlns:w=\""+W+"\"><w:body>"+body+"</w:body></w:document>");
        return zip(parts);
    }
    private static String text(String s) {
        if (s == null) throw new IllegalArgumentException("null");
        StringBuilder out = new StringBuilder();
        for (int i=0;i<s.length();) {
            int cp=s.codePointAt(i); i+=Character.charCount(cp);
            if (!(cp==9||cp==10||cp==13||(cp>=32&&cp<=0xd7ff)||(cp>=0xe000&&cp<=0xfffd)||(cp>=0x10000&&cp<=0x10ffff))) throw new IllegalArgumentException("invalid XML character");
            if(cp=='&') out.append("&amp;"); else if(cp=='<') out.append("&lt;"); else if(cp=='>') out.append("&gt;"); else if(cp==13) out.append("&#13;"); else out.appendCodePoint(cp);
        }
        return out.toString();
    }
    private static byte[] zip(Map<String,String> parts) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try (ZipOutputStream zip=new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for(Map.Entry<String,String> part:parts.entrySet()) {
                ZipEntry entry=new ZipEntry(part.getKey()); entry.setTime(0L);
                zip.putNextEntry(entry); zip.write(part.getValue().getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
            }
        }
        if(bytes.size()>1024*1024) throw new IOException("package limit");
        return bytes.toByteArray();
    }
    static final String XML="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
    private static final String TYPES="http://schemas.openxmlformats.org/package/2006/content-types";
    private static final String RELS="http://schemas.openxmlformats.org/package/2006/relationships";
    private static final String OFFICE="http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static String rootRels(String target) { return XML+"<Relationships xmlns=\""+RELS+"\"><Relationship Id=\"rId1\" Type=\""+OFFICE+"/officeDocument\" Target=\""+target+"\"/></Relationships>"; }
    private static String contentTypes(String overrides) { return XML+"<Types xmlns=\""+TYPES+"\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>"+overrides+"</Types>"; }
    static String typesXml(){return contentTypes(override("/word/document.xml",MIME+".main+xml"));}
    static String relsXml(){return rootRels("word/document.xml");}
    private static String override(String path,String type) { return "<Override PartName=\""+path+"\" ContentType=\""+type+"\"/>"; }
}
