package salve.core.reports;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Pure format renderer; no UI, tool registration, I/O to storage, or automatic export. */
final class ExcelReportDraft {
    static final String MIME="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    static final String EXTENSION=".xlsx";
    static final String S="http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private final List<List<String>> rows;
    private ExcelReportDraft(List<List<String>> rows) { this.rows=rows; }
    static ExcelReportDraft draft(List<List<String>> input) {
        if(input==null||input.isEmpty()||input.size()>500) throw new IllegalArgumentException("row limits");
        List<List<String>> copy=new ArrayList<>(); int cells=0,chars=0;
        for(List<String> row:input) {
            if(row==null||row.isEmpty()||row.size()>26) throw new IllegalArgumentException("column limits");
            List<String> values=new ArrayList<>();
            for(String value:row) {
                if(value==null||value.length()>2000||++cells>5000||(chars+=value.length())>100000) throw new IllegalArgumentException("cell limits");
                text(value); values.add(value);
            }
            copy.add(Collections.unmodifiableList(values));
        }
        return new ExcelReportDraft(Collections.unmodifiableList(copy));
    }
    List<List<String>> preview() { return rows; }
    // Only call from an explicit confirmation of this exact immutable table.
    byte[] renderConfirmed(boolean confirmed) throws IOException {
        if(!confirmed) throw new IllegalStateException("export not confirmed");
        StringBuilder sheet=new StringBuilder();
        for(int r=0;r<rows.size();r++) {
            sheet.append("<row r=\"").append(r+1).append("\">");
            for(int c=0;c<rows.get(r).size();c++) {
                String address=String.valueOf((char)('A'+c))+(r+1);
                // Everything is an inline literal string, including spreadsheet formula prefixes.
                sheet.append("<c r=\"").append(address).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(text(rows.get(r).get(c))).append("</t></is></c>");
            }
            sheet.append("</row>");
        }
        Map<String,String> parts=fixedParts();
        parts.put("xl/worksheets/sheet1.xml",XML+"<worksheet xmlns=\""+S+"\"><sheetData>"+sheet+"</sheetData></worksheet>");
        return zip(parts);
    }
    static Map<String,String> fixedParts() {
        Map<String,String> parts=new LinkedHashMap<>();
        parts.put("[Content_Types].xml",contentTypes(override("/xl/workbook.xml",MIME+".main+xml")+override("/xl/worksheets/sheet1.xml","application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml")));
        parts.put("_rels/.rels",rootRels("xl/workbook.xml"));
        parts.put("xl/workbook.xml",XML+"<workbook xmlns=\""+S+"\" xmlns:r=\""+OFFICE+"\"><sheets><sheet name=\"Informe\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        parts.put("xl/_rels/workbook.xml.rels",XML+"<Relationships xmlns=\""+RELS+"\"><Relationship Id=\"rId1\" Type=\""+OFFICE+"/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
        return parts;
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
    private static String override(String path,String type) { return "<Override PartName=\""+path+"\" ContentType=\""+type+"\"/>"; }
}
