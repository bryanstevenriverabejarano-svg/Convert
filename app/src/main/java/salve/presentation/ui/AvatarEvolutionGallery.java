package salve.presentation.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.view.MotionEvent;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import salve.avatar.AvatarGrowthCatalog;
import salve.avatar.AvatarAdultTurnaround;
import salve.avatar.AvatarGrowthTimeline;

import java.io.InputStream;

/** Read-only historical illustrations: current live avatar and sleep/wake are untouched. */
public final class AvatarEvolutionGallery extends LinearLayout {
    private final ImageView illustration;
    private final TextView label;
    private final AvatarExpressionGallery expressions;
    private final AvatarGrowthTimeline.Stage chronological;
    private Bitmap displayed;
    private AvatarGrowthCatalog.Entry selected;
    private final LinearLayout turnControls;
    private final Button turnPlay;
    private int angleIndex;
    private Runnable pendingTurn;
    private float dragStartX;

    public AvatarEvolutionGallery(Context context,long firstAwakeAt,long now){
        super(context);
        setOrientation(VERTICAL);
        setPadding(dp(6),dp(8),dp(6),dp(8));
        chronological=AvatarGrowthTimeline.chronological(firstAwakeAt,now);
        TextView title=new TextView(context);
        title.setText("Salve · Historia visual");
        title.setTextSize(20);title.setTextColor(Color.WHITE);
        addView(title);
        TextView explanation=new TextView(context);
        explanation.setText(firstAwakeAt<=0||now<firstAwakeAt
                ? "No hay fecha de primer despertar confirmada. Explora las etapas artísticas."
                : "Día digital "+(1+(now-firstAwakeAt)/AvatarGrowthTimeline.DAY)
                    +" · Etapas artísticas, no edad humana. Tu avatar activo no cambia.");
        explanation.setTextColor(0xFFB3C5D1);explanation.setTextSize(14);
        addView(explanation);
        illustration=new ImageView(context);
        illustration.setScaleType(ImageView.ScaleType.FIT_CENTER);
        illustration.setBackgroundColor(0xFF131D2D);
        addView(illustration,new LayoutParams(-1,dp(300)));
        label=new TextView(context);label.setTextColor(0xFFBFE4FF);label.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(label,new LayoutParams(-1,-2));
        turnControls=new LinearLayout(context);turnControls.setOrientation(HORIZONTAL);
        Button left=new Button(context);left.setText("← Anterior");left.setAllCaps(false);left.setOnClickListener(v->{stopTurn();turn(-1);});
        Button right=new Button(context);right.setText("Siguiente →");right.setAllCaps(false);right.setOnClickListener(v->{stopTurn();turn(1);});
        turnPlay=new Button(context);turnPlay.setText("Giro 360°");turnPlay.setAllCaps(false);turnPlay.setOnClickListener(v->{if(pendingTurn!=null)stopTurn();else startTurn();});
        turnControls.addView(left,new LayoutParams(0,-2,1));turnControls.addView(turnPlay,new LayoutParams(0,-2,1));turnControls.addView(right,new LayoutParams(0,-2,1));addView(turnControls,new LayoutParams(-1,-2));
        illustration.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,orr,ob)->placeTurnaround());
        illustration.setOnTouchListener((v,event)->{
            if(selected==null||selected.stage!=AvatarGrowthTimeline.Stage.ADULT)return false;
            if(event.getAction()==MotionEvent.ACTION_DOWN){dragStartX=event.getX();return true;}
            if(event.getAction()==MotionEvent.ACTION_UP){float delta=event.getX()-dragStartX;
                if(Math.abs(delta)>dp(24)){stopTurn();turn(delta<0?1:-1);}else v.performClick();return true;}return true;
        });
        for(AvatarGrowthCatalog.Entry entry:AvatarGrowthCatalog.entries()){
            Button button=new Button(context);
            button.setText((entry.stage==chronological?"▶ ":"")+entry.label+" · "+entry.milestone);
            button.setOnClickListener(v->show(entry));
            addView(button);
        }
        expressions=new AvatarExpressionGallery(context);
        addView(expressions,new LayoutParams(-1,-2));
        AvatarGrowthCatalog.Entry initial=AvatarGrowthCatalog.find(chronological);
        show(initial==null?AvatarGrowthCatalog.find(AvatarGrowthTimeline.Stage.ADULT):initial);
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private void show(AvatarGrowthCatalog.Entry entry){
        if(entry==null)return;
        stopTurn();selected=entry;angleIndex=0;
        expressions.setStage(entry.stage);
        boolean adult=entry.stage==AvatarGrowthTimeline.Stage.ADULT;
        turnControls.setVisibility(adult?VISIBLE:GONE);
        if(adult){showAngle(0);return;}
        illustration.setScaleType(ImageView.ScaleType.FIT_CENTER);
        showBitmap(entry.asset);
        illustration.setContentDescription("Concepto visual: "+entry.label);
        label.setText(entry.label+" · "+entry.milestone+(entry.stage==chronological?" · etapa cronológica":"")
                +(displayed==null?" · imagen no disponible":" · concepto, no equipado"));
    }
    private void showBitmap(String asset){
        Bitmap next=null;
        try(InputStream input=getContext().getAssets().open(asset)){
            BitmapFactory.Options opt=new BitmapFactory.Options();opt.inSampleSize=1;opt.inScaled=false;
            next=BitmapFactory.decodeStream(input,null,opt);
        }catch(Exception missing){/* no cross-stage substitution */}
        illustration.setImageDrawable(null);
        if(displayed!=null)displayed.recycle();
        displayed=next;
        if(next!=null)illustration.setImageBitmap(next);
    }
    private void showAngle(int index){
        if(selected==null||selected.stage!=AvatarGrowthTimeline.Stage.ADULT)return;
        AvatarAdultTurnaround.Frame frame=AvatarAdultTurnaround.frame(index);angleIndex=frame.index;
        showBitmap(frame.asset);
        if(displayed!=null&&(displayed.getWidth()!=1024||displayed.getHeight()!=1536)){illustration.setImageDrawable(null);displayed.recycle();displayed=null;}
        placeTurnaround();
        illustration.setContentDescription("Salve adulta: "+frame.label+" "+frame.angle+" grados");
        label.setText(selected.label+" · "+frame.angle+"° · "+frame.label+(displayed==null?" · imagen no disponible":" · previsualización, no equipada"));
        if(displayed==null)stopTurn();
    }
    private void placeTurnaround(){
        if(selected==null||selected.stage!=AvatarGrowthTimeline.Stage.ADULT||displayed==null)return;
        AvatarAdultTurnaround.Placement p=AvatarAdultTurnaround.place(AvatarAdultTurnaround.frame(angleIndex),illustration.getWidth(),illustration.getHeight());
        if(p==null)return;
        Matrix matrix=new Matrix();matrix.setScale(p.scale,p.scale);matrix.postTranslate(p.x,p.y);
        illustration.setScaleType(ImageView.ScaleType.MATRIX);illustration.setImageMatrix(matrix);
    }
    private void turn(int delta){showAngle(AvatarAdultTurnaround.step(angleIndex,delta));}
    private void stopTurn(){
        if(pendingTurn!=null){removeCallbacks(pendingTurn);pendingTurn=null;}
        if(turnPlay!=null)turnPlay.setText("Giro 360°");
    }
    private void startTurn(){
        if(selected==null||selected.stage!=AvatarGrowthTimeline.Stage.ADULT||!isAttachedToWindow()||!hasWindowFocus()||displayed==null)return;
        stopTurn();turnPlay.setText("Pausar giro");
        pendingTurn=new Runnable(){@Override public void run(){
            if(pendingTurn!=this||!isAttachedToWindow()||!hasWindowFocus()||selected==null||selected.stage!=AvatarGrowthTimeline.Stage.ADULT){stopTurn();return;}
            turn(1);if(pendingTurn==this)postDelayed(this,650);
        }};postDelayed(pendingTurn,650);
    }
    @Override public void onWindowFocusChanged(boolean hasWindowFocus){super.onWindowFocusChanged(hasWindowFocus);if(!hasWindowFocus)stopTurn();}
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(displayed==null&&selected!=null)show(selected);
    }
    @Override protected void onDetachedFromWindow(){
        stopTurn();
        illustration.setImageDrawable(null);
        if(displayed!=null){displayed.recycle();displayed=null;}
        super.onDetachedFromWindow();
    }
}
