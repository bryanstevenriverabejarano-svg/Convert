package salve.avatar;

import org.junit.Test;
import java.util.HashSet;
import static org.junit.Assert.*;

public class AvatarAdultTurnaroundTest {
    @Test public void eightUniqueNativeFramesAndApprovedFrontal(){
        HashSet<String> assets=new HashSet<>();
        for(int i=0;i<8;i++){var f=AvatarAdultTurnaround.frame(i);assertEquals(i,f.index);assertEquals(i*45,f.angle);assertTrue(assets.add(f.asset));assertTrue(f.asset.endsWith(".png"));}
        assertEquals(AvatarAdultTurnaround.FRONT,AvatarAdultTurnaround.frame(0).asset);
        assertNotEquals(AvatarSleepPreviewSequence.ADULT_REFERENCE,AvatarAdultTurnaround.frame(0).asset);
        assertEquals(AvatarGrowthCatalog.find(AvatarGrowthTimeline.Stage.ADULT).asset,AvatarAdultTurnaround.frame(0).asset);
    }
    @Test public void wrapWorksInBothDirectionsAndExtremeInputs(){
        for(int i=-1000;i<=1000;i++){int k=AvatarAdultTurnaround.frame(i).index;assertTrue(k>=0&&k<8);assertEquals(k,AvatarAdultTurnaround.step(k,8));assertEquals(k,AvatarAdultTurnaround.step(AvatarAdultTurnaround.step(k,1),-1));}
        assertEquals(7,AvatarAdultTurnaround.step(0,-1));assertEquals(0,AvatarAdultTurnaround.step(7,1));assertEquals(6,AvatarAdultTurnaround.step(Integer.MAX_VALUE,Integer.MAX_VALUE));
    }
    @Test public void allDirectionsUseUniformHeightAndFootAnchor(){
        for(int[] size:new int[][]{{934,843},{340,500},{1080,1800},{2000,400}}){
            float baseline=Float.NaN,height=Float.NaN;
            for(int i=0;i<8;i++){var f=AvatarAdultTurnaround.frame(i);var p=AvatarAdultTurnaround.place(f,size[0],size[1]);assertNotNull(p);assertTrue(p.scale>0);assertEquals(size[0]/2f,p.x+f.feetX*p.scale,0.01f);
                float floor=p.y+f.bottom*p.scale;float h=(f.bottom-f.top)*p.scale;
                assertTrue(p.x+f.left*p.scale>=-.01f);assertTrue(p.x+f.right*p.scale<=size[0]+.01f);
                if(i==0){baseline=floor;height=h;}else{assertEquals(baseline,floor,.01f);assertEquals(height,h,.01f);}
            }
        }
        assertNull(AvatarAdultTurnaround.place(null,500,500));assertNull(AvatarAdultTurnaround.place(AvatarAdultTurnaround.frame(0),0,100));
    }
    @Test public void adultTurnaroundDoesNotReplaceAnyOtherStage(){
        for(AvatarGrowthTimeline.Stage s:AvatarGrowthTimeline.Stage.values())if(s!=AvatarGrowthTimeline.Stage.ADULT)assertFalse(AvatarGrowthCatalog.find(s).asset.contains("turnaround"));
        assertEquals(AvatarGrowthTimeline.Stage.ADULT,AvatarGrowthTimeline.selectLive(AvatarGrowthTimeline.Stage.MATURE_ADULT,AvatarGrowthTimeline.Stage.ADULT,java.util.EnumSet.of(AvatarGrowthTimeline.Scene.FRONT,AvatarGrowthTimeline.Scene.TURN)));
    }
}