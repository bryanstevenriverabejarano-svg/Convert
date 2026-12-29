package salve.core.visual;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;

public class VisualSemanticRecallTest {
    private static String id(int n){return String.format(java.util.Locale.ROOT,"00000000-0000-0000-0000-%012d",n);}
    private static float[] vec(int i){float[] v=new float[768];v[i]=1;return v;}
    @Test public void onlyExplicitQuery(){
        assertEquals("un circulo rojo",VisualSemanticRecall.query("Busca en mis recuerdos visuales: un circulo rojo"));
        assertNull(VisualSemanticRecall.query("Dijo: busca en mis recuerdos visuales: foto"));
        assertNull(VisualSemanticRecall.query("Busca en mis recuerdos visuales:"));
        assertNull(VisualSemanticRecall.query("Busca en mis recuerdos visuales: uno\ndos"));
        assertNull(VisualSemanticRecall.query("Busca en mis recuerdos visuales: "+"a".repeat(241)));
    }
    @Test public void explicitVisualDispatchReservedEvenWhenGenericMemoryParserMatches(){
        String s="Busca en mis recuerdos visuales: un objeto geometrico";
        assertTrue(salve.core.memory.LocalMemoryInspection.handles(s)); // UI must still keep it local-only
        assertTrue(VisualSemanticRecall.requested(s));
        assertTrue(VisualSemanticRecall.requested("Busca en mis recuerdos visuales:"));
        assertNull(VisualSemanticRecall.query("Busca en mis recuerdos visuales:"));
        assertFalse(VisualSemanticRecall.requested("Busca en mis recuerdos el objeto geometrico"));
        assertFalse(VisualSemanticRecall.requested("Guarda literalmente: busca en mis recuerdos visuales: un objeto"));
    }
    @Test public void validatesUuidOnlyAndBounds(){
        assertTrue(VisualSemanticRecall.validIds(new String[]{id(1),id(2)}));
        assertFalse(VisualSemanticRecall.validIds(new String[]{id(1),id(1)}));
        assertFalse(VisualSemanticRecall.validIds(new String[]{"../photo.jpg"}));
        assertFalse(VisualSemanticRecall.validIds(new String[201]));
        assertFalse(VisualSemanticRecall.validIds(new String[]{}));
    }
    @Test public void similarityOnlyForFiniteCompatibleSpace(){
        assertEquals(1,VisualSemanticRecall.similarity(vec(0),vec(0)),1e-6);
        assertEquals(0,VisualSemanticRecall.similarity(vec(0),vec(1)),1e-6);
        float[] negative=vec(0);negative[0]=-1;
        assertEquals(-1,VisualSemanticRecall.similarity(vec(0),negative),1e-6);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsE5Dimensions(){VisualSemanticRecall.similarity(vec(0),new float[384]);}
    @Test(expected=IllegalArgumentException.class) public void rejectsZero(){VisualSemanticRecall.similarity(vec(0),new float[768]);}
    @Test(expected=IllegalArgumentException.class) public void rejectsNan(){float[] v=vec(1);v[0]=Float.NaN;VisualSemanticRecall.similarity(vec(0),v);}
    @Test public void ranksAcrossBatchesWithoutChangingIds(){
        List<VisualSemanticRecall.Hit> hits=VisualSemanticRecall.top(Arrays.asList(new VisualSemanticRecall.Hit(id(1),.2f),new VisualSemanticRecall.Hit(id(2),.9f),new VisualSemanticRecall.Hit(id(3),.4f),new VisualSemanticRecall.Hit(id(4),.8f)));
        assertEquals(3,hits.size());assertEquals(id(2),hits.get(0).id);assertEquals(id(4),hits.get(1).id);assertEquals(id(3),hits.get(2).id);
    }
    @Test public void acceptsOnlyAuthorisedFiniteDescendingCompleteTop(){
        String[] req={id(1),id(2),id(3),id(4)};
        assertEquals(3,VisualSemanticRecall.validate(req,new String[]{id(2),id(1),id(4)},new float[]{.9f,.6f,.2f},4,4).size());
        assertNull(VisualSemanticRecall.validate(req,new String[]{id(2),id(2),id(4)},new float[]{.9f,.6f,.2f},4,4));
        assertNull(VisualSemanticRecall.validate(req,new String[]{id(2),id(5),id(4)},new float[]{.9f,.6f,.2f},4,4));
        assertNull(VisualSemanticRecall.validate(req,new String[]{id(2),id(1),id(4)},new float[]{.6f,.9f,.2f},4,4));
        assertNull(VisualSemanticRecall.validate(req,new String[]{id(2),id(1),id(4)},new float[]{Float.NaN,.6f,.2f},4,4));
        assertNull(VisualSemanticRecall.validate(req,new String[]{id(2)},new float[]{.9f},4,4));
    }
    @Test public void incompleteCoverageIsRepresentableNotClaimOfAbsence(){
        String[] req={id(1),id(2),id(3)};
        assertEquals(1,VisualSemanticRecall.validate(req,new String[]{id(2)},new float[]{.3f},3,1).size());
        assertEquals(0,VisualSemanticRecall.validate(req,new String[]{},new float[]{},3,0).size());
        assertNull(VisualSemanticRecall.validate(req,new String[]{id(2)},new float[]{.9f},0,1));
        assertNull(VisualSemanticRecall.validate(req,new String[]{id(2)},new float[]{.9f},4,1));
    }
}
