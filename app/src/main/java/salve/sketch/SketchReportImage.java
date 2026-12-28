package salve.sketch;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import java.util.function.BooleanSupplier;

/** Rasterizes ONLY the already selected visible scene, never screen contents, repository lookup or memory. */
public final class SketchReportImage {
    private static final int MAX_SIDE=1024;
    private SketchReportImage(){}
    public static boolean available(SketchScene scene){
        return scene!=null&&Float.isFinite(scene.width)&&Float.isFinite(scene.height)&&scene.width>0&&scene.height>0
                &&(!scene.isObservedPreview()||TransientSketchPreview.resolve(scene.key)==scene);
    }
    public static Bitmap capture(SketchScene selected,BooleanSupplier ownerCurrent){
        if(!ownerCurrent.getAsBoolean()||!available(selected))return null;
        // The viewer already prepares this same animation. Do not select or search for another scene.
        SketchAnimation animation=Sketches.animation(selected);
        if(animation==null||!animation.scene.cacheKey.equals(selected.cacheKey)||!available(selected)||!ownerCurrent.getAsBoolean())return null;
        float scale=MAX_SIDE/Math.max(selected.width,selected.height);
        int width=Math.min(MAX_SIDE,Math.round(selected.width*scale));
        int height=Math.min(MAX_SIDE,Math.round(selected.height*scale));
        if(width<32||height<32)return null; // no disproportionate stretching of extreme aspect ratios
        Bitmap bitmap=null;
        try{
            bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(0xFF0B1628);
            Canvas canvas=new Canvas(bitmap);
            new SketchPainter(2f).draw(canvas,animation,1e6f,new RectF(0,0,width,height),1f,false);
            if(!ownerCurrent.getAsBoolean()||!available(selected)){bitmap.recycle();return null;}
            return bitmap;
        }catch(RuntimeException|OutOfMemoryError failed){if(bitmap!=null&&!bitmap.isRecycled())bitmap.recycle();return null;}
    }
}
