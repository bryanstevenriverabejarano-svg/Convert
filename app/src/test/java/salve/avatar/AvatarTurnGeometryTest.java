package salve.avatar;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class AvatarTurnGeometryTest {
    private static JsonObject sheets() throws Exception {
        Path p=Paths.get("src/main/assets/avatar/realistic/manifest.json");
        if(!Files.exists(p))p=Paths.get("app/src/main/assets/avatar/realistic/manifest.json");
        return JsonParser.parseString(new String(Files.readAllBytes(p),StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("sheets");
    }
    private static AvatarTurnGeometry[] collection()throws Exception{
        JsonObject sheets=sheets();AvatarTurnGeometry[] result=new AvatarTurnGeometry[8];
        for(int i=0;i<8;i++){
            JsonObject spec=sheets.getAsJsonObject(i==0?"base_hd":"view_hd_0"+(i+1));
            assertFalse("No old eye patch",spec.has("eyeOverlay"));
            assertFalse("No old alternate",spec.has("alternate"));
            JsonObject g=spec.getAsJsonObject("turnGeometry");
            assertEquals(AvatarTurnGeometry.COLLECTION,g.get("collection").getAsString());
            result[i]=new AvatarTurnGeometry(spec.get("width").getAsInt(),spec.get("height").getAsInt(),
                    g.get("opaqueTop").getAsInt(),g.get("opaqueBottom").getAsInt(),
                    g.get("visibleLeft").getAsInt(),g.get("visibleRight").getAsInt(),
                    g.get("footCenterX").getAsFloat(),spec.get("anchorX").getAsFloat());
        }return result;
    }
    private static float envelope(AvatarTurnGeometry[] c){
        float e=0;for(AvatarTurnGeometry g:c)e=Math.max(e,g.normalizedEnvelope);return e;
    }
    @Test public void actualViewsSharePlantAndOpaqueHeightAtMonitorScale()throws Exception{
        AvatarTurnGeometry[] c=collection();float e=envelope(c);
        assertTrue(e<AvatarTurnGeometry.BASE_HEIGHT*.76f);
        for(float h:new float[]{160,320,640,1536}){
            float u=h/1536f;
            for(AvatarTurnGeometry g:c){
                AvatarTurnGeometry.Placement p=g.stage(h,0,e);
                assertEquals(-13*u,p.top+g.opaqueBottom*p.scale,.001f);
                assertEquals(-1521*u,p.top+g.opaqueTop*p.scale,.001f);
                assertEquals(0,p.left+g.footCenterX*p.scale,.001f);
                assertEquals(g.width/(float)g.height,(p.right-p.left)/(p.bottom-p.top),.0001f);
                assertTrue(p.left+g.visibleLeft*p.scale>=-h*.38f);
                assertTrue(p.left+g.visibleRight*p.scale<=h*.38f);
            }
        }
    }
    @Test public void galleryNeverShrinksOneAngleIndependentlyOrClipsVisibleSides()throws Exception{
        AvatarTurnGeometry[] c=collection();float e=envelope(c);
        for(float[] dimensions:new float[][]{{95,180},{180,95},{320,320},{180,500},{1024,1536}}){
            float w=dimensions[0],h=dimensions[1],u=Math.min(w/e,h/1536f)*.94f;
            for(AvatarTurnGeometry g:c){
                AvatarTurnGeometry.Placement p=g.gallery(w,h,e);
                float bottom=p.top+g.opaqueBottom*p.scale;
                assertEquals(h/2f+(768-13)*u,bottom,.001f);
                assertEquals(1508*u,(g.opaqueBottom-g.opaqueTop)*p.scale,.001f);
                assertEquals(w/2f,p.left+g.footCenterX*p.scale,.001f);
                assertTrue(p.left+g.visibleLeft*p.scale>=0);
                assertTrue(p.left+g.visibleRight*p.scale<=w);
                assertTrue(p.top+g.opaqueTop*p.scale>=0);
                assertTrue(bottom<=h);
            }
        }
    }
    @Test public void exactMirrorFourAndSixHaveComplementaryPivotsAndIdenticalScale()throws Exception{
        AvatarTurnGeometry[] c=collection();AvatarTurnGeometry a=c[3],b=c[5];
        assertEquals(1365,a.width);assertEquals(2048,b.height);
        assertEquals(a.width,a.footCenterX+b.footCenterX,.0001f);
        assertEquals(a.opaqueTop,b.opaqueTop);assertEquals(a.opaqueBottom,b.opaqueBottom);
        assertEquals(a.sourceScale,b.sourceScale,0);
        assertEquals(a.normalizedEnvelope,b.normalizedEnvelope,.0001f);
        assertEquals(a.width,a.visibleLeft+b.visibleRight);
        assertEquals(a.width,a.visibleRight+b.visibleLeft);
    }
    @Test public void exactMirrorTwoAndEightHaveComplementaryPivotsAndIdenticalScale()throws Exception{
        AvatarTurnGeometry[] c=collection();AvatarTurnGeometry a=c[1],b=c[7];
        assertEquals(1024,a.width);assertEquals(1536,b.height);
        assertEquals(a.width,a.footCenterX+b.footCenterX,.0001f);
        assertEquals(a.opaqueTop,b.opaqueTop);assertEquals(a.opaqueBottom,b.opaqueBottom);
        assertEquals(a.sourceScale,b.sourceScale,0);
        assertEquals(a.normalizedEnvelope,b.normalizedEnvelope,.0001f);
        assertEquals(a.width,a.visibleLeft+b.visibleRight);
        assertEquals(a.width,a.visibleRight+b.visibleLeft);
    }
    @Test public void shorterHistoricalLeftProfileIsUniformlyNormalized()throws Exception{
        AvatarTurnGeometry[] c=collection();AvatarTurnGeometry right=c[2],left=c[6];
        assertEquals(2005,right.opaqueBottom-right.opaqueTop);
        assertEquals(1928,left.opaqueBottom-left.opaqueTop);
        assertEquals(2005f/1928f,left.sourceScale/right.sourceScale,.0001f);
        assertEquals(1508f,(left.opaqueBottom-left.opaqueTop)*left.sourceScale,.001f);
        assertEquals(1508f,(right.opaqueBottom-right.opaqueTop)*right.sourceScale,.001f);
    }
    @Test public void approvedFrontKeepsExactExistingLivingCoordinateSpace()throws Exception{
        AvatarTurnGeometry[] c=collection();AvatarTurnGeometry.Placement p=c[0].stage(1536,0,envelope(c));
        assertEquals(-512,p.left,0);assertEquals(-1536,p.top,0);assertEquals(512,p.right,0);assertEquals(0,p.bottom,0);
    }
    @Test public void actualTimedAutomaticSpinNeverSelectsOldFramesForCompleteCollection(){
        java.util.Set<String> available=new java.util.HashSet<>();
        available.add("base");available.add("views");
        for(int i=2;i<=8;i++)available.add("view_hd_0"+i);
        for(int i=1;i<=4;i++)available.add("turn_g"+i);
        AvatarTurn spin=new AvatarTurn();java.util.Set<String> used=new java.util.HashSet<>();
        java.util.Set<String> legacy=new java.util.HashSet<>();
        for(int i=0;i<120;i++){
            int view=spin.view(true,false,false,i/120f,i/100f);
            String current=AvatarTurn.intermediateSheet(view,true);
            assertNull(current);
            String sheet=AvatarTurn.viewSheet(AvatarTurn.fallback(view),available);
            used.add(sheet);
            String old=AvatarTurn.intermediateSheet(view,false);
            if(old!=null)legacy.add(old);
        }
        assertEquals(8,used.size());
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("turn_g1","turn_g2","turn_g3","turn_g4")),legacy);
        for(int i=0;i<8;i++){
            spin.grab(i/8f);
            assertEquals(i,spin.view(true,false,true,-1,2+i*.1f));
            assertNull(AvatarTurn.intermediateSheet(i,true));
            assertNull(AvatarTurn.intermediateSheet(i,false));
        }
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsWrongAnchor(){
        new AvatarTurnGeometry(1024,1536,5,1525,0,1024,512,.4f);
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsUnreasonableContentHeight(){
        new AvatarTurnGeometry(1024,1536,20,500,0,1024,512,.5f);
    }
}
