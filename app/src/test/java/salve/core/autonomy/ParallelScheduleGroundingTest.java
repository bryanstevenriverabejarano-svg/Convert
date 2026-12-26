package salve.core.autonomy;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import static org.junit.Assert.*;
public class ParallelScheduleGroundingTest {
    private static final String REQUEST="2 trabajadores. A dura 3 minutos, B dura 5, C dura 4 despues de A, D dura 2 despues de A, E dura 6 despues de B y C, F dura 3 despues de D. Calcula el tiempo minimo y verifica con una herramienta. Da horarios y explica.";
    private static JsonObject obj(String s){return JsonParser.parseString(s).getAsJsonObject();}
    @Test public void actualNaturalInputMatchesIndependentData(){
        JsonObject x=ParallelScheduleGrounding.parse(REQUEST);
        assertNotNull(x);
        ParallelScheduleGrounding.Interpretation frame=ParallelScheduleGrounding.interpret(REQUEST);
        assertTrue(frame.note().contains("Unidad compartida inferida en B, C, D, E, F"));
        assertEquals("minuto",frame.units.commonUnit());
        assertEquals(obj("{\"durations\":[3,5,4,2,6,3],\"edges\":[[0,2],[0,3],[1,4],[2,4],[3,5]],\"workers\":2}"),x);
        assertTrue(ParallelScheduleGrounding.matches(x,obj("{\"durations\":[3,5,4,2,6,3],\"edges\":[[3,5],[2,4],[0,3],[0,2],[1,4]],\"workers\":2}")));
        assertFalse(ParallelScheduleGrounding.matches(x,obj("{\"durations\":[3,5,4,2,6,3],\"edges\":[[0,2]],\"workers\":2}")));
    }
    @Test public void newLabelsAndUnitsAreNotHardcoded(){
        JsonObject x=ParallelScheduleGrounding.parse("3 trabajadores. X dura 2 horas; Z tarda 5 despues de X; M dura 4 despues de Z. Calcula el tiempo minimo.");
        assertNotNull(x);assertEquals(obj("{\"durations\":[2,5,4],\"edges\":[[0,1],[1,2]],\"workers\":3}"),x);
    }
    @Test public void refusesUnknownOrConflictingAndExtraConstraints(){
        for(String bad:new String[]{
            REQUEST.replace("despues de B y C","despues de B y Z"),
            REQUEST.replace("B dura 5","A dura 5"),
            REQUEST.replace("B dura 5","B dura 5 horas"),
            REQUEST.replace("C dura 4","C dura 4 si llueve"),
            REQUEST+" No puede empezar antes de las 10.",
            REQUEST+" No uses herramientas.",
            REQUEST.replace("2 trabajadores","varios trabajadores")
        })assertNull(bad,ParallelScheduleGrounding.parse(bad));
    }
}
