package salve.core.conversation;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
public class ContextualUnitScopeTest {
    @Test public void omittedUnitsInheritOnlyAnUnambiguousScope(){
        ContextualUnitScope.Resolution time=ContextualUnitScope.resolve(Arrays.asList("minutos","","min",null));
        assertEquals(ContextualUnitScope.Status.UNIFORM,time.status);
        assertEquals("minuto",time.commonUnit());assertEquals(ContextualUnitScope.Origin.INFERRED,time.fields.get(1).origin);
        assertEquals(ContextualUnitScope.Origin.EXPLICIT,time.fields.get(2).origin);
        ContextualUnitScope.Resolution cooking=ContextualUnitScope.resolve(Arrays.asList("","gramos",""));
        assertEquals("gramo",cooking.fields.get(0).unit);assertEquals(ContextualUnitScope.Origin.INFERRED,cooking.fields.get(2).origin);
        assertEquals("centimetro",ContextualUnitScope.resolve(Arrays.asList("cm","")).fields.get(1).unit);
    }
    @Test public void ambiguityDoesNotInventUnits(){
        ContextualUnitScope.Resolution mixed=ContextualUnitScope.resolve(Arrays.asList("minutos","","horas"));
        assertEquals(ContextualUnitScope.Status.AMBIGUOUS,mixed.status);
        assertEquals(ContextualUnitScope.Origin.UNKNOWN,mixed.fields.get(1).origin);
        assertEquals(ContextualUnitScope.Status.ABSENT,ContextualUnitScope.resolve(Arrays.asList("","")).status);
        assertEquals(ContextualUnitScope.Status.MIXED_EXPLICIT,ContextualUnitScope.resolve(Arrays.asList("cm","m")).status);
    }
}
