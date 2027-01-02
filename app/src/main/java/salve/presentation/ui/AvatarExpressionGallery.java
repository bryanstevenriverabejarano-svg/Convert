package salve.presentation.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.InputStream;
import salve.avatar.AvatarExpressionAtlas;
import salve.avatar.AvatarExpressionSequence;
import salve.avatar.AvatarSleepPreviewSequence;
import salve.avatar.AvatarGrowthTimeline.Stage;
import salve.avatar.AvatarStageMotionCatalog.Cue;
import salve.core.scene.AvatarExpressionChoice.Situation;

/** Local, read-only expression study. Does not alter live avatar or infer emotions. */
public final class AvatarExpressionGallery extends LinearLayout {
    private final ImageView illustration;
    private final TextView label;
    private final LinearLayout controls;
    private final Button play;
    private final Button choose;
    private final TextView choiceStatus;
    private final java.util.concurrent.atomic.AtomicLong choiceGeneration=new java.util.concurrent.atomic.AtomicLong();
    private volatile boolean attached, focused;
    private Stage stage;
    private Cue cue=Cue.NEUTRAL;
    private Situation situation=Situation.FREE;
    private Bitmap displayed;
    private Bitmap clipSheet;
    private Runnable pendingFrame;
    private boolean sleepPreview;
    private float previewScale=1f;
    private int previewWakeRepair=-1;

    public AvatarExpressionGallery(Context context){
        super(context);setOrientation(VERTICAL);
        label=new TextView(context);label.setTextColor(0xFFBFE4FF);label.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(label,new LayoutParams(-1,-2));
        illustration=new ImageView(context);illustration.setScaleType(ImageView.ScaleType.FIT_CENTER);
        illustration.setBackgroundColor(0xFF131D2D);addView(illustration,new LayoutParams(-1,dp(240)));
        controls=new LinearLayout(context);controls.setOrientation(VERTICAL);addView(controls,new LayoutParams(-1,-2));
        play=new Button(context);play.setText("Ver gesto de prueba");play.setAllCaps(false);play.setEnabled(false);
        play.setOnClickListener(v->{cancelChoice();playSelected();});addView(play,new LayoutParams(-1,-2));
        LinearLayout sleepControls=new LinearLayout(context);sleepControls.setOrientation(HORIZONTAL);
        Button wakePreview=new Button(context);wakePreview.setText("Ver despertar");wakePreview.setAllCaps(false);
        wakePreview.setOnClickListener(v->playSleepPreview(true));sleepControls.addView(wakePreview,new LayoutParams(0,-2,1));
        Button sleepPreviewButton=new Button(context);sleepPreviewButton.setText("Ver dormir");sleepPreviewButton.setAllCaps(false);
        sleepPreviewButton.setOnClickListener(v->playSleepPreview(false));sleepControls.addView(sleepPreviewButton,new LayoutParams(0,-2,1));
        addView(sleepControls,new LayoutParams(-1,-2));
        illustration.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,orr,ob)->{if(sleepPreview)positionSleepImage();});
        choose=new Button(context);choose.setAllCaps(false);choose.setText("Que Salve elija un gesto");
        choose.setOnClickListener(v->requestChoice());addView(choose,new LayoutParams(-1,-2));
        choiceStatus=new TextView(context);choiceStatus.setTextColor(0xFFBFE4FF);
        choiceStatus.setText("Elección visual temporal del modelo local; no cambia el avatar activo.");
        addView(choiceStatus,new LayoutParams(-1,-2));
        TextView sceneLabel=new TextView(context);sceneLabel.setTextColor(0xFFBFE4FF);
        sceneLabel.setText("Situación imaginaria opcional (no impone un gesto)");
        addView(sceneLabel,new LayoutParams(-1,-2));
        android.widget.Spinner scene=new android.widget.Spinner(context);
        android.widget.ArrayAdapter<String> sceneAdapter=new android.widget.ArrayAdapter<>(context,android.R.layout.simple_spinner_item,
                new String[]{"Libre","Descubrimiento","Logro","Obstáculo","Pausa tranquila"});
        sceneAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        scene.setAdapter(sceneAdapter);
        scene.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,android.view.View view,int pos,long id){
                Situation next=Situation.values()[pos];if(next!=situation){situation=next;cancelChoice();}
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent){if(situation!=Situation.FREE){situation=Situation.FREE;cancelChoice();}}
        });
        addView(scene,new LayoutParams(-1,-2));
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}

    public void setStage(Stage chosen){
        cancelChoice();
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
        cancelChoice();
        stopClip();cue=requested;resetSleepFraming();clearImage();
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
    private void cancelChoice(){
        // A View may receive a focus callback while its constructor is still running.
        if(choiceGeneration==null||choose==null||choiceStatus==null)return;
        choiceGeneration.incrementAndGet();
        choose.setEnabled(true);
        choiceStatus.setText("Elección visual temporal del modelo local; no cambia el avatar activo.");
    }
    private void requestChoice(){
        if(!attached||!focused||stage==null)return;
        stopClip();long generation=choiceGeneration.incrementAndGet();Stage chosen=stage;Situation stimulus=situation;
        choose.setEnabled(false);choiceStatus.setText("Salve está eligiendo una expresión...");
        java.util.function.BooleanSupplier current=()->attached&&focused&&choiceGeneration.get()==generation;
        salve.core.MotorConversacional.previewAvatarExpression(chosen,stimulus,current,result->{
            if(!current.getAsBoolean())return;
            post(()->{
                if(!current.getAsBoolean()||stage!=chosen||situation!=stimulus)return;
                choose.setEnabled(true);
                if(result.status==salve.core.scene.CoverScene.Status.READY&&result.stage==stage&&result.cue!=null){
                    if(showCue(result.cue)){
                        choiceStatus.setText("Salve eligió: "+text(result.cue)+". Previsualización temporal.");
                        playSelected();
                    }else choiceStatus.setText("La expresión elegida no está disponible en esta etapa.");
                }else choiceStatus.setText(result.message());
            });
        });
    }
    private void stopClip(){
        if(pendingFrame!=null){removeCallbacks(pendingFrame);pendingFrame=null;}
        if(clipSheet!=null){clipSheet.recycle();clipSheet=null;}
    }
    private void playSelected(){
        AvatarExpressionSequence.Clip clip=AvatarExpressionSequence.find(stage,cue);
        if(clip==null)return;
        stopClip();resetSleepFraming();clearImage();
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
    private void resetSleepFraming(){
        sleepPreview=false;
        illustration.setScaleType(ImageView.ScaleType.FIT_CENTER);
        illustration.setBackgroundColor(0xFF131D2D);
    }
    private void playSleepPreview(boolean waking){
        if(stage==null||!attached||!focused)return;
        cancelChoice();stopClip();clearImage();
        final Stage chosen=stage;
        java.util.List<AvatarSleepPreviewSequence.Frame> frames=AvatarSleepPreviewSequence.frames(chosen,waking);
        if(frames.isEmpty()){label.setText("Animación no disponible para esta etapa.");return;}
        sleepPreview=true;
        illustration.setBackgroundColor(chosen==Stage.ADULT?0xFF131D2D:0xFFFBF6ED);
        showSleepFrame(chosen,frames,waking,0);
    }
    private void showSleepFrame(Stage chosen,java.util.List<AvatarSleepPreviewSequence.Frame> frames,boolean waking,int index){
        if(!attached||!focused||!sleepPreview||stage!=chosen||index<0||index>=frames.size())return;
        clearImage();AvatarSleepPreviewSequence.Frame f=frames.get(index);
        try(InputStream input=getContext().getAssets().open(f.asset)){
            BitmapFactory.Options options=new BitmapFactory.Options();options.inScaled=false;
            displayed=BitmapFactory.decodeStream(input,null,options);
        }catch(Exception invalid){displayed=null;}
        if(displayed==null){label.setText("Fotograma no disponible; no se sustituye por otra etapa.");stopClip();return;}
        previewScale=f.scale;previewWakeRepair=salve.avatar.WakeRepairFrames.logicalIndexForAsset(f.asset);illustration.setImageBitmap(displayed);positionSleepImage();
        String action=waking?"Despertar":"Dormir";
        illustration.setContentDescription(action+", fotograma "+(index+1));
        label.setText(action+" · "+(index+1)+" / "+frames.size()+" · previsualización");
        pendingFrame=()->{pendingFrame=null;if(index+1<frames.size())showSleepFrame(chosen,frames,waking,index+1);
            else if(attached&&focused&&stage==chosen&&sleepPreview)label.setText(action+" · previsualización terminada");};
        postDelayed(pendingFrame,f.millis);
    }
    private void positionSleepImage(){
        if(!sleepPreview||displayed==null)return;
        if(stage!=Stage.ADULT){illustration.setScaleType(ImageView.ScaleType.FIT_CENTER);return;}
        int w=illustration.getWidth(),h=illustration.getHeight();if(w<=0||h<=0)return;
        float scale=Math.min((float)w/displayed.getWidth(),(float)h/displayed.getHeight())*previewScale;
        if(previewWakeRepair>=0) scale=Math.min((float)w/displayed.getWidth(),scale*1536f/salve.avatar.WakeRepairFrames.referenceHeight(previewWakeRepair));
        Matrix matrix=new Matrix();matrix.setScale(scale,scale);
        matrix.postTranslate((w-displayed.getWidth()*scale)/2f,h-displayed.getHeight()*scale+displayed.getHeight()*scale*salve.avatar.WakeRepairFrames.bottomOffsetFraction(previewWakeRepair));
        illustration.setScaleType(ImageView.ScaleType.MATRIX);illustration.setImageMatrix(matrix);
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
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();attached=true;focused=hasWindowFocus();if(stage!=null&&displayed==null)showCue(cue);}
    @Override public void onWindowFocusChanged(boolean hasWindowFocus){super.onWindowFocusChanged(hasWindowFocus);focused=hasWindowFocus;if(!hasWindowFocus){cancelChoice();if(sleepPreview)stopClip();}}
    @Override protected void onDetachedFromWindow(){attached=false;focused=false;cancelChoice();stopClip();clearImage();super.onDetachedFromWindow();}
}
