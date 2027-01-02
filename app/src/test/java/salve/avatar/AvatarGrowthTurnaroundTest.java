package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
import salve.avatar.AvatarGrowthTimeline.Stage;
public class AvatarGrowthTurnaroundTest {
    @Test public void reviewedViewsOnly(){
        assertEquals(8,AvatarGrowthTurnaround.frames(Stage.INFANT).size());
        assertEquals(8,AvatarGrowthTurnaround.frames(Stage.MATURE_ADULT).size());
        assertEquals(5,AvatarGrowthTurnaround.frames(Stage.CHILD).size());
        assertEquals(180,AvatarGrowthTurnaround.frame(Stage.CHILD,2).angle);
        assertEquals(270,AvatarGrowthTurnaround.frame(Stage.CHILD,3).angle);
        assertEquals(315,AvatarGrowthTurnaround.frame(Stage.CHILD,-1).angle);
        assertEquals(0,AvatarGrowthTurnaround.step(Stage.CHILD,4,1));
        assertEquals(8,AvatarGrowthTurnaround.frames(Stage.TEEN).size());
        assertEquals(90,AvatarGrowthTurnaround.frame(Stage.TEEN,2).angle);
        assertEquals(270,AvatarGrowthTurnaround.frame(Stage.TEEN,6).angle);
        assertTrue(AvatarGrowthTurnaround.frames(Stage.ADULT).isEmpty());
        assertEquals(180,AvatarGrowthTurnaround.frame(Stage.INFANT,4).angle);
        assertEquals(315,AvatarGrowthTurnaround.frame(Stage.INFANT,-1).angle);
        assertEquals(0,AvatarGrowthTurnaround.step(Stage.INFANT,7,1));
        assertEquals(7,AvatarGrowthTurnaround.step(Stage.MATURE_ADULT,0,-1));
    }
    @Test public void allFramesFitAndShareFloor(){
        for(Stage s:new Stage[]{Stage.INFANT,Stage.CHILD,Stage.TEEN,Stage.MATURE_ADULT}){
            for(int[] size:new int[][]{{320,300},{1080,900},{240,360}}){
                float sameHeight=-1;
                for(int i=0;i<AvatarGrowthTurnaround.frames(s).size();i++){
                    AvatarGrowthTurnaround.Frame f=AvatarGrowthTurnaround.frame(s,i);
                    AvatarGrowthTurnaround.Placement p=AvatarGrowthTurnaround.place(s,i,size[0],size[1]);
                    assertTrue(p.x+f.left*p.scale>=0);
                    assertTrue(p.x+f.right*p.scale<=size[0]);
                    assertTrue(p.y+f.top*p.scale>=0);
                    assertEquals(size[1]*.91f,p.y+f.bottom*p.scale,.01f);
                    float h=(f.bottom-f.top)*p.scale;if(sameHeight<0)sameHeight=h;else assertEquals(sameHeight,h,.01f);
                }
            }
        }
        assertNull(AvatarGrowthTurnaround.place(Stage.CHILD,0,0,300));
    }
}
