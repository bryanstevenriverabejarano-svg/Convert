package salve.sketch;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SketchPaintCandidatesTest {
    private static final int WHITE=0xFFFFFFFF, BLACK=0xFF000000;
    private static int[] paper(int w,int h){int[] a=new int[w*h];Arrays.fill(a,WHITE);return a;}
    private static void line(int[] a,int w,int x1,int y1,int x2,int y2){
        int dx=Integer.signum(x2-x1),dy=Integer.signum(y2-y1);
        for(int x=x1,y=y1;;x+=dx,y+=dy){a[y*w+x]=BLACK;if(x==x2&&y==y2)break;}
    }
    private static void box(int[] a,int w,int x1,int y1,int x2,int y2){
        line(a,w,x1,y1,x2,y1);line(a,w,x2,y1,x2,y2);
        line(a,w,x2,y2,x1,y2);line(a,w,x1,y2,x1,y1);
    }
    private static boolean inside(float[] p,float x,float y){
        boolean in=false;
        for(int i=0,j=p.length-2;i<p.length;j=i,i+=2)
            if((p[i+1]>y)!=(p[j+1]>y)&&x<(p[j]-p[i])*(y-p[i+1])/(p[j+1]-p[i+1])+p[i])in=!in;
        return in;
    }
    private static void assertNoInkCovered(int[] a,int w,int h,SketchPaintCandidates.Candidate c){
        float[] p=c.points();assertTrue(p.length>=8&&p.length<=2048);assertTrue(inside(p,c.labelX,c.labelY));
        int painted=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            if(!inside(p,x/(float)(w-1),y/(float)(h-1)))continue;
            assertEquals(WHITE,a[y*w+x]);assertTrue(x>0&&x<w-1&&y>0&&y<h-1);painted++;
        }
        assertTrue(painted>0);
        for(float v:p)assertTrue(Float.isFinite(v)&&v>0f&&v<1f);
    }

    @Test public void exactClosedRectangleAndNoMaskMutation(){
        int w=64;int[] a=paper(w,w);box(a,w,8,9,38,40);int[] before=a.clone();
        List<SketchPaintCandidates.Candidate> c=SketchPaintCandidates.find(w,w,a);
        assertEquals(1,c.size());assertEquals("R1",c.get(0).id);assertFalse(c.get(0).partial);
        assertEquals(1f,c.get(0).coverage,0f);assertEquals(8,c.get(0).points().length);
        assertNoInkCovered(a,w,w,c.get(0));assertArrayEquals(before,a);
        float[] points=c.get(0).points();points[0]=-1;assertTrue(c.get(0).points()[0]>0);
        assertTrue(inside(c.get(0).points(),20f/63,20f/63));assertFalse(inside(c.get(0).points(),6f/63,6f/63));
    }
    @Test public void onePixelGapAndDiagonalCornerGapAreNotClosed(){
        int w=64;int[] a=paper(w,w);box(a,w,8,8,38,38);
        a[8*w+20]=WHITE;assertTrue(SketchPaintCandidates.find(w,w,a).isEmpty());
        a[8*w+20]=BLACK;a[8*w+8]=WHITE;
        assertTrue(SketchPaintCandidates.find(w,w,a).isEmpty());
    }
    @Test public void concaveRegionDoesNotFillItsExteriorNotch(){
        int w=64;int[] a=paper(w,w);
        line(a,w,8,8,40,8);line(a,w,40,8,40,20);line(a,w,40,20,20,20);
        line(a,w,20,20,20,40);line(a,w,20,40,8,40);line(a,w,8,40,8,8);
        List<SketchPaintCandidates.Candidate> c=SketchPaintCandidates.find(w,w,a);
        assertEquals(1,c.size());assertFalse(c.get(0).partial);
        assertTrue(inside(c.get(0).points(),14f/63,30f/63));
        assertFalse(inside(c.get(0).points(),30f/63,30f/63));assertNoInkCovered(a,w,w,c.get(0));
    }
    @Test public void nestedContourOnlyUsesSafePartialRectangleOutsideHole(){
        int w=64;int[] a=paper(w,w);box(a,w,8,8,55,55);box(a,w,25,25,38,38);
        List<SketchPaintCandidates.Candidate> c=SketchPaintCandidates.find(w,w,a);
        assertEquals(2,c.size());assertTrue(c.get(0).partial);assertFalse(c.get(1).partial);
        assertTrue(c.get(0).coverage>=.35f&&c.get(0).coverage<1f);
        assertFalse(inside(c.get(0).points(),31f/63,31f/63));
        assertTrue(inside(c.get(1).points(),31f/63,31f/63));
        for(SketchPaintCandidates.Candidate x:c)assertNoInkCovered(a,w,w,x);
        SketchPaintProgram.Result selected=SketchPaintCandidates.parse("region R1 #112233\nregion R2 #ABCDE0",c);
        assertTrue(selected.usable());assertEquals(1,SketchPaintCandidates.selectedPartialCount(selected,c));
    }
    @Test public void grammarUsesOnlyMeasuredIdsAndParserRejectsUnknownDuplicateOrInventedCoordinates(){
        int w=64;int[] a=paper(w,w);box(a,w,9,9,45,45);
        List<SketchPaintCandidates.Candidate> c=SketchPaintCandidates.find(w,w,a);
        String grammar=SketchPaintCandidates.gbnf(c);
        assertTrue(grammar.contains("id ::= \"R1\"\n"));assertFalse(grammar.contains("\"R2\""));assertTrue(grammar.contains("none"));
        SketchPaintProgram.Result plan=SketchPaintCandidates.parse("region R1 #4499CC",c);
        assertTrue(plan.usable());assertEquals(0xFF4499CC,plan.regions.get(0).argb);
        assertArrayEquals(c.get(0).points(),plan.regions.get(0).points(),0f);
        SketchPaintProgram.Result abstain=SketchPaintCandidates.parse("none",c);
        assertFalse(abstain.usable());assertEquals(0,abstain.rejected);assertTrue(abstain.regions.isEmpty());
        for(String bad:new String[]{"region R2 #112233","region R1 #112233\nregion R1 #AABBCC",
                "region R1 #112233\nnone","rect #4499CC 10 10 30 20","region R1 #112233 0 0 100 100"}){
            SketchPaintProgram.Result r=SketchPaintCandidates.parse(bad,c);
            assertFalse(bad,r.usable());assertTrue(r.regions.isEmpty());assertEquals(1,r.rejected);
        }
    }
    @Test public void boundedCandidatesAndUntrustedRasterRejected(){
        int w=128;int[] a=paper(w,w);
        for(int y=0;y<3;y++)for(int x=0;x<3;x++)box(a,w,8+x*35,8+y*35,26+x*35,26+y*35);
        List<SketchPaintCandidates.Candidate> c=SketchPaintCandidates.find(w,w,a);
        assertEquals(8,c.size());for(int i=0;i<8;i++)assertEquals("R"+(i+1),c.get(i).id);
        int[] colored=a.clone();colored[0]=0xFFBB0022;assertTrue(SketchPaintCandidates.find(w,w,colored).isEmpty());
        colored[0]=0x00FFFFFF;assertTrue(SketchPaintCandidates.find(w,w,colored).isEmpty());
        assertTrue(SketchPaintCandidates.find(w,w,new int[3]).isEmpty());
        assertTrue(SketchPaintCandidates.find(w,w,paper(w,w)).isEmpty());
    }
    @Test public void exteriorBoundaryAloneCannotCloseAnOutline(){
        int w=64;int[] a=paper(w,w);
        line(a,w,0,10,40,10);line(a,w,40,10,40,40);line(a,w,40,40,0,40);
        assertTrue(SketchPaintCandidates.find(w,w,a).isEmpty());
    }
    @Test public void paintingPreviewLeavesTheOriginalStrokesAndMotifsUnchanged(){
        int w=64;int[] a=paper(w,w);box(a,w,8,8,38,38);
        List<SketchPaintCandidates.Candidate> candidates=SketchPaintCandidates.find(w,w,a);
        SketchScene original=SketchScene.originalPreview(ShapeProgram.parse("rect 10 10 80 80\nline 10 10 90 90\ncircle 50 50 10"));
        assertNotNull(original);
        float[] before=original.strokes.get(0).clone();
        SketchScene colored=SketchScene.paintedPreview(original,SketchPaintCandidates.parse("region R1 #112233",candidates));
        assertNotNull(colored);assertTrue(original.paintRegions.isEmpty());assertEquals(1,colored.paintRegions.size());
        assertArrayEquals(before,original.strokes.get(0),0f);assertArrayEquals(before,colored.strokes.get(0),0f);
        assertNotSame(original.strokes.get(0),colored.strokes.get(0));
        assertEquals(original.motifs.size(),colored.motifs.size());
        assertNull(SketchScene.paintedPreview(original,SketchPaintCandidates.parse("none",candidates)));
        TransientSketchPreview.expire(original.key);TransientSketchPreview.expire(colored.key);
    }
}
