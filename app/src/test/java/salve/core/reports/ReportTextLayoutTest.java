package salve.core.reports;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class ReportTextLayoutTest {
    @Test public void simpleSectionsAndTablesStayLiteral() {
        List<ReportTextLayout.Line> lines=ReportTextLayout.lines("# Datos\n| Concepto | Valor |\n| --- | --- |\n| Total | =2+2 |",100,String::length);
        assertEquals(3,lines.size());
        assertTrue(lines.get(0).heading);
        assertEquals("Datos",lines.get(0).text);
        assertTrue(lines.get(1).table);
        assertTrue(lines.get(2).table);
        assertTrue(lines.get(2).text.contains("=2+2")); // displayed as literal text, never computed
    }

    @Test public void longTokenWrapsWithoutDroppingUnicode() {
        String token="ABC😀DEFGHIJKLMN";
        List<ReportTextLayout.Line> lines=ReportTextLayout.lines(token,4,String::length);
        StringBuilder all=new StringBuilder();
        for(ReportTextLayout.Line line:lines){assertTrue(line.text.length()<=4);all.append(line.text);}
        assertEquals(token,all.toString());
    }

    @Test public void rejectsOversizeAndControlInputs() {
        assertThrows(IllegalArgumentException.class,()->ReportTextLayout.lines("x".repeat(24001),80,String::length));
        assertThrows(IllegalArgumentException.class,()->ReportTextLayout.lines("x"+(char)0+"y",80,String::length));
        assertThrows(IllegalArgumentException.class,()->ReportTextLayout.lines("x\n".repeat(1300),80,String::length));
    }
}
