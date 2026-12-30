package salve.presentation.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.InputStream;
import salve.avatar.AvatarExpressionAtlas;
import salve.avatar.AvatarExpressionSequence;
import salve.avatar.AvatarGrowthTimeline.Stage;
import salve.avatar.AvatarStageMotionCatalog.Cue;

/** Local, read-only expression study. Does not alter live avatar or infer emotions. */
public final class AvatarExpressionGallery extends LinearLayout {
    private final ImageView illustration;
    private final TextView label;
    private final LinearLayout controls;
    private final Button play;
    private Stage stage;
    private Cue cue=Cue.NEUTRAL;
    private Bitmap displayed;
    private Bitmap clipSheet;
    private Runnable pendingFrame;

    public AvatarExpressionGallery(Context context){
        super(context);setOrientation(VERTICAL);
        label=new TextView(context);label.setTextColor(0xFFBFE4FF);label.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(label,new LayoutParams(-1,-2));
        illustration=new ImageView(context);illustration.setScaleType(ImageView.ScaleType.FIT_CENTER);
        illustration.setBackgroundColor(0xFF131D2D);addView(illustration,new LayoutParams(-1,dp(240)));
        controls=new LinearLayout(context);controls.setOrientation(VERTICAL);addView(controls,new LayoutParams(-1,-2));
        play=new Button(context);play.setText("Ver gesto de prueba");play.setAllCaps(false);play.setEnabled(false);
        play.setOnClickListener(v->playSelected());addView(play,new LayoutParams(-1,-2));
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}

    public void setStage(Stage chosen){
        stage=chosen;cue=Cue.NEUTRAL;controls.removeAllViews();
        LinearLayout row=null;
        for(AvatarExpressionAtlas.Frame f:AvatarExpressionAtlas.entries(stage)){
            if(f.cell%2==0){row=new LinearLayout(getContext());row.setOrientation(HORIZONTAL);controls.addView(row,new LayoutParams(-1,-2));}
            Button b=new Button(getContext());b.setText(text(f.cue));b.setAllCaps(false);
            b.setOnClickListener(v->showCue(f.cue));row.addView(b,new LayoutParams(0,-2,1));
        }
        showCue(cue);
    }

    /** Can be called with a deliberately selected cue. Missing art is explicit, never borrowed. */
    public boolean showCue(Cue requested){
        stopClip();cue=requested;clearImage();
        play.setEnabled(AvatarExpressionSequence.find(stage,requested)!=null);
        AvatarExpressionAtlas.Frame frame=AvatarExpressionAtlas.find(stage,requested);
        if(frame==null){label.setText("Expresion no disponible para esta etapa.");return false;}
        Bitmap sheet=null;
        try(InputStream input=getContext().getAssets().open(frame.asset)){
            sheet=BitmapFactory.decodeStream(input);
            if(sheet!=null){int[] b=frame.bounds(sheet.getWidth(),sheet.getHeight());
                displayed=Bitmap.createBitmap(sheet,b[0],b[1],b[2]-b[0],b[3]-b[1]);}
        }catch(Exception invalid){displayed=null;}
        finally{if(sheet!=null&&sheet!=displayed)sheet.recycle();}
        if(displayed!=null)illustration.setImageBitmap(displayed);
        illustration.setContentDescription("Concepto de expresion: "+text(requested));
        label.setText(text(requested)+(displayed!=null?" - Estudio visual, no animacion activa":" - Imagen no disponible"));
        return displayed!=null;
    }
    private void stopClip(){
        if(pendingFrame!=null){removeCallbacks(pendingFrame);pendingFrame=null;}
        if(clipSheet!=null){clipSheet.recycle();clipSheet=null;}
    }
    private void playSelected(){
        AvatarExpressionSequence.Clip clip=AvatarExpressionSequence.find(stage,cue);
        if(clip==null)return;
        stopClip();clearImage();
        try(InputStream input=getContext().getAssets().open(clip.asset)){
            clipSheet=BitmapFactory.decodeStream(input);
        }catch(Exception invalid){clipSheet=null;}
        if(clipSheet==null){label.setText("Gesto no disponible");return;}
        label.setText(text(clip.cue)+" - previsualizacion de "+clip.count()+" fotogramas");
        showFrame(clip,0);
    }
    private void showFrame(AvatarExpressionSequence.Clip clip,int index){
        if(clipSheet==null||clip.stage!=stage||clip.cue!=cue){stopClip();return;}
        clearImage();
        int[] b=clip.bounds(index,clipSheet.getWidth(),clipSheet.getHeight());
        displayed=Bitmap.createBitmap(clipSheet,b[0],b[1],b[2]-b[0],b[3]-b[1]);
        illustration.setImageBitmap(displayed);
        pendingFrame=()->{
            pendingFrame=null;
            if(index+1<clip.count())showFrame(clip,index+1);
            else{stopClip();label.setText(text(clip.cue)+" - previsualizacion terminada");}
        };
        postDelayed(pendingFrame,clip.frameMillis(index));
    }
    private void clearImage(){
        illustration.setImageDrawable(null);
        if(displayed!=null){displayed.recycle();displayed=null;}
    }
    private static String text(Cue c){
        if(c==null)return "Expresion";
        switch(c){
            case NEUTRAL:return "Neutral";
            case WARM:return "Sonrisa";
            case CURIOUS:return "Curiosidad";
            case THINK:return "Concentracion";
            case ANGRY:return "Enojo";
            case SAD:return "Tristeza";
            case SURPRISED:return "Sorpresa";
            case SHY:return "Timidez";
            case REST:return "Descanso";
            default:return "Gesto";
        }
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();if(stage!=null&&displayed==null)showCue(cue);}
    @Override protected void onDetachedFromWindow(){stopClip();clearImage();super.onDetachedFromWindow();}
}
