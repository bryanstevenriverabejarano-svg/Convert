package salve.core;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;
public class PdfTextLayoutTest {
    @Test public void longTokenNeverOverflows() {
        String token = "abcdefghijklmnopqrstuvwxyz";
        List<String> lines = PdfTextLayout.wrap(token, 5, String::length);
        assertEquals(token, String.join("", lines));
        assertTrue(lines.stream().allMatch(line -> line.length() <= 5));
    }
    @Test public void surrogatePairsAreNotSeparated() {
        String token = "😀😀😀";
        List<String> lines = PdfTextLayout.wrap(token, 1, line -> line.codePointCount(0, line.length()));
        assertEquals(3, lines.size());
        assertEquals(token, String.join("", lines));
    }
}
