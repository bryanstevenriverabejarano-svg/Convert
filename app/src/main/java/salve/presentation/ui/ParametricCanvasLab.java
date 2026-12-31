package salve.presentation.ui;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import salve.core.scene.ParametricSceneLab;
import salve.core.scene.ParametricGeometryLab;
/** Isolated Canvas adapter for typed geometry laboratory. Not the live avatar or ObjectLabCard. */
public final class ParametricCanvasLab {
    public static final int BACKGROUND=0xFF081C2C;
    private ParametricCanvasLab(){}
    public static void draw(Canvas canvas,ParametricSceneLab scene,int width,int height){
        if(canvas==null||scene==null||width<=0||height<=0)return;
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setStyle(Paint.Style.FILL);paint.setColor(BACKGROUND);
        canvas.drawRect(0,0,width,height,paint);
        float side=Math.min(width,height);
        canvas.save();try{
            canvas.translate((width-side)/2,(height-side)/2);canvas.scale(side/ParametricSceneLab.WORLD,side/ParametricSceneLab.WORLD);canvas.clipRect(0,0,ParametricSceneLab.WORLD,ParametricSceneLab.WORLD);
            for(ParametricSceneLab.Node node:scene.snapshot()){
                if(!node.visible)continue;
                java.util.List<ParametricGeometryLab.Point> p=node.shape().points();
                Path path=new Path();path.moveTo((float)p.get(0).x,(float)p.get(0).y);
                for(int i=1;i<p.size();i++)path.lineTo((float)p.get(i).x,(float)p.get(i).y);
                path.close();paint.setColor(color(node.color));canvas.drawPath(path,paint);
            }
        }finally{canvas.restore();}
    }
    private static int color(ParametricSceneLab.Color c){
        switch(c){case RED:return 0xFFFF775C;case BLUE:return 0xFF48BDF1;case GREEN:return 0xFF75D99D;case WHITE:return 0xFFEAF2FA;case YELLOW:return 0xFFFFD35F;default:return 0xFF95A6BA;}
    }
}
