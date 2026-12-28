package salve.core.reports;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedReportLayoutTest {
    @Test public void literalKeepsAllMarkdownWhitespaceAndBlankLines() {
        String body="  # Title  \n|---|\n\n  A  B  ";
        List<ReportTextLayout.Line> lines=ReportTextLayout.literalLines(body,100,String::length);
        assertEquals(4,lines.size());assertEquals("  # Title  ",lines.get(0).text);
        assertEquals("|---|",lines.get(1).text);assertEquals("",lines.get(2).text);
        assertEquals("  A  B  ",lines.get(3).text);
        for(ReportTextLayout.Line line:lines){assertFalse(line.heading);assertFalse(line.table);}
    }
    @Test public void wrappingNeverLosesCharactersOrBreaksSurrogatePair() {
        String body="  A😀 B  ";
        List<ReportTextLayout.Line> lines=ReportTextLayout.literalLines(body,3,s->s.codePointCount(0,s.length()));
        StringBuilder reconstructed=new StringBuilder();for(ReportTextLayout.Line line:lines)reconstructed.append(line.text);
        assertEquals(body,reconstructed.toString());
    }
    @Test public void normalLayoutRemainsMarkdownFriendly() {
        List<ReportTextLayout.Line> lines=ReportTextLayout.lines("# Title\n|---|",100,String::length);
        assertEquals(1,lines.size());assertEquals("Title",lines.get(0).text);assertTrue(lines.get(0).heading);
    }

    @Test public void maximumAcceptedSourceWrapsWithoutDroppingAnyCharacter() {
        StringBuilder source=new StringBuilder();
        while(source.length()<1800)source.append(source.length()%37==0?'#':' ');
        String text=source.toString();
        List<ReportTextLayout.Line> lines=ReportTextLayout.literalLines(text,57,String::length);
        StringBuilder all=new StringBuilder();for(ReportTextLayout.Line line:lines)all.append(line.text);
        assertEquals(1800,all.length());assertEquals(text,all.toString());
    }
}
