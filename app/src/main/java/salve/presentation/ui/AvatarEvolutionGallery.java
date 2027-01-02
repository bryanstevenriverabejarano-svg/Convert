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
import salve.avatar.GrowthGalleryGesture;
import salve.avatar.AvatarGrowthTurnaround;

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
    private float dragStartX, dragStartY;
    private boolean dragging, horizontalLocked;

    public AvatarEvolutionGallery(Context context,long firstAwakeAt,long now){
        super(context);
        setOrientation(VERTICAL);
        setPadding(dp(6),dp(8),dp(6),dp(8));
        chronological=AvatarGrowthTimeline.chronological(firstAwakeAt,now);
        TextView title=new TextView(context);
        title.setText("Salve ┬À Historia visual");
        title.setTextSize(20);title.setTextColor(Color.WHITE);
        addView(title);
        TextView explanation=new TextView(context);
        explanation.setText(firstAwakeAt<=0||now<firstAwakeAt
                ? "No hay fecha de primer despertar confirmada. Explora las etapas art├¡sticas."
                : "D├¡a digital "+(1+(now-firstAwakeAt)/AvatarGrowthTimeline.DAY)
                    +" ┬À Etapas art├¡sticas, no edad humana. Tu avatar activo no cambia.");
        explanation.setTextColor(0xFFB3C5D1);explanation.setTextSize(14);
        addView(explanation);
        TextView hint=new TextView(context);hint.setText("Arrastre corto: giro. Arrastre largo: otra etapa.");hint.setTextColor(0xFFB3C5D1);addView(hint);
        illustration=new ImageView(context);
        illustration.setScaleType(ImageView.ScaleType.FIT_CENTER);
        illustration.setBackgroundColor(0xFF08143D);
        addView(illustration,new LayoutParams(-1,dp(300)));
        label=new TextView(context);label.setTextColor(0xFFBFE4FF);label.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(label,new LayoutParams(-1,-2));
        turnControls=new LinearLayout(context);turnControls.setOrientation(HORIZONTAL);
        Button left=new Button(context);left.setText("ÔåÉ Anterior");left.setAllCaps(false);left.setOnClickListener(v->{stopTurn();turn(-1);});
        Button right=new Button(context);right.setText("Siguiente ÔåÆ");right.setAllCaps(false);right.setOnClickListener(v->{stopTurn();turn(1);});
        turnPlay=new Button(context);turnPlay.setText("Giro 360┬░");turnPlay.setAllCaps(false);turnPlay.setOnClickListener(v->{if(pendingTurn!=null)stopTurn();else startTurn();});
        turnControls.addView(left,new LayoutParams(0,-2,1));turnControls.addView(turnPlay,new LayoutParams(0,-2,1));turnControls.addView(right,new LayoutParams(0,-2,1));addView(turnControls,new LayoutParams(-1,-2));
        illustration.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,orr,ob)->placeTurnaround());
        illustration.setOnTouchListener((v,event)->{
            if(selected==null)return false;
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                dragStartX=event.getX();dragStartY=event.getY();dragging=true;horizontalLocked=false;stopTurn();return true;
            }
            if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN){
                resetDrag();return true;
            }
            if(!dragging)return false;
            GrowthGalleryGesture.Result result=GrowthGalleryGesture.classify(event.getX()-dragStartX,event.getY()-dragStartY,v.getWidth(),getResources().getDisplayMetrics().density);
            if(action==MotionEvent.ACTION_MOVE){
                if(!horizontalLocked && result==GrowthGalleryGesture.Result.VERTICAL){resetDrag();return false;}
                if(result!=GrowthGalleryGesture.Result.NONE && result!=GrowthGalleryGesture.Result.VERTICAL){horizontalLocked=true;if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);}
                return true;
            }
            if(action==MotionEvent.ACTION_UP){
                resetDrag();
                switch(result){
                    case STAGE_NEXT:changeStage(1);break;
                    case STAGE_PREVIOUS:changeStage(-1);break;
                    case TURN_NEXT:turn(1);break;
                    case TURN_PREVIOUS:turn(-1);break;
                    case NONE:v.performClick();break;
                    default:break;
                }
                return true;
            }
            return true;
        });
        for(AvatarGrowthCatalog.Entry entry:AvatarGrowthCatalog.entries()){
            Button button=new Button(context);
            button.setText((entry.stage==chronological?"ÔûÂ ":"")+entry.label+" ┬À "+entry.milestone);
            button.setOnClickListener(v->show(entry));
            addView(button);
        }
        expressions=new AvatarExpressionGallery(context);
        addView(expressions,new LayoutParams(-1,-2));
        AvatarGrowthCatalog.Entry initial=AvatarGrowthCatalog.find(chronological);
        show(initial==null?AvatarGrowthCatalog.find(AvatarGrowthTimeline.Stage.ADULT):initial);
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private void resetDrag(){dragging=false;horizontalLocked=false;if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);}
    private void changeStage(int delta){
        if(selected==null)return;
        int current=AvatarGrowthCatalog.entries().indexOf(selected);
        int next=GrowthGalleryGesture.stage(current,delta,AvatarGrowthCatalog.entries().size());
        if(current!=next)show(AvatarGrowthCatalog.entries().get(next));
    }
    private void show(AvatarGrowthCatalog.Entry entry){
        if(entry==null)return;
        resetDrag();stopTurn();selected=entry;angleIndex=0;
        expressions.setStage(entry.stage);
        boolean available=hasTurn();
        turnControls.setVisibility(available?VISIBLE:GONE);
        turnPlay.setText(turnLabel());
        if(available){showAngle(0);return;}
        illustration.setScaleType(ImageView.ScaleType.FIT_CENTER);
        showBitmap(entry.asset);
        illustration.setContentDescription("Concepto visual: "+entry.label);
        label.setText(entry.label+" ┬À "+entry.milestone+(entry.stage==chronological?" ┬À etapa cronol├│gica":"")
                +(displayed==null?" ┬À imagen no disponible":" ┬À frontal original; giro pendiente"));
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
    private boolean hasTurn(){return selected!=null&&(selected.stage==AvatarGrowthTimeline.Stage.ADULT||!AvatarGrowthTurnaround.frames(selected.stage).isEmpty());}
    private String turnLabel(){return selected!=null&&selected.stage!=AvatarGrowthTimeline.Stage.ADULT&&AvatarGrowthTurnaround.frames(selected.stage).size()<8?"Vistas disponibles":"Giro 360°";}
    private void showAngle(int index){
        if(!hasTurn())return;
        if(selected.stage!=AvatarGrowthTimeline.Stage.ADULT){
            AvatarGrowthTurnaround.Frame g=AvatarGrowthTurnaround.frame(selected.stage,index);
            angleIndex=Math.floorMod(index,AvatarGrowthTurnaround.frames(selected.stage).size());
            showBitmap(g.asset);
            if(displayed!=null&&(displayed.getWidth()!=g.width||displayed.getHeight()!=g.height)){illustration.setImageDrawable(null);displayed.recycle();displayed=null;}
            placeTurnaround();
            illustration.setContentDescription(selected.label+": "+g.label+" "+g.angle+" grados");
            label.setText(selected.label+" · "+g.angle+"° · "+g.label+" · "+AvatarGrowthTurnaround.frames(selected.stage).size()+" de 8 vistas"+(displayed==null?" · imagen no disponible":" · previsualización, no equipada"));
            if(displayed==null)stopTurn();return;
        }
        AvatarAdultTurnaround.Frame frame=AvatarAdultTurnaround.frame(index);angleIndex=frame.index;
        showBitmap(frame.asset);
        if(displayed!=null&&(displayed.getWidth()!=1024||displayed.getHeight()!=1536)){illustration.setImageDrawable(null);displayed.recycle();displayed=null;}
        placeTurnaround();
        illustration.setContentDescription("Salve adulta: "+frame.label+" "+frame.angle+" grados");
        label.setText(selected.label+" ┬À "+frame.angle+"┬░ ┬À "+frame.label+(displayed==null?" ┬À imagen no disponible":" ┬À previsualizaci├│n, no equipada"));
        if(displayed==null)stopTurn();
    }
    private void placeTurnaround(){
        if(!hasTurn()||displayed==null)return;
        if(selected.stage!=AvatarGrowthTimeline.Stage.ADULT){
            AvatarGrowthTurnaround.Placement p=AvatarGrowthTurnaround.place(selected.stage,angleIndex,illustration.getWidth(),illustration.getHeight());
            if(p==null)return;
            Matrix matrix=new Matrix();matrix.setScale(p.scale,p.scale);matrix.postTranslate(p.x,p.y);
            illustration.setScaleType(ImageView.ScaleType.MATRIX);illustration.setImageMatrix(matrix);return;
        }
        AvatarAdultTurnaround.Placement p=AvatarAdultTurnaround.place(AvatarAdultTurnaround.frame(angleIndex),illustration.getWidth(),illustration.getHeight());
        if(p==null)return;
        Matrix matrix=new Matrix();matrix.setScale(p.scale,p.scale);matrix.postTranslate(p.x,p.y);
        illustration.setScaleType(ImageView.ScaleType.MATRIX);illustration.setImageMatrix(matrix);
    }
    private void turn(int delta){if(!hasTurn())return;showAngle(selected.stage==AvatarGrowthTimeline.Stage.ADULT?AvatarAdultTurnaround.step(angleIndex,delta):AvatarGrowthTurnaround.step(selected.stage,angleIndex,delta));}
    private void stopTurn(){
        if(pendingTurn!=null){removeCallbacks(pendingTurn);pendingTurn=null;}
        if(turnPlay!=null)turnPlay.setText(turnLabel());
    }
    private void startTurn(){
        if(!hasTurn()||!isAttachedToWindow()||!hasWindowFocus()||displayed==null)return;
        stopTurn();turnPlay.setText("Pausar giro");
        pendingTurn=new Runnable(){@Override public void run(){
            if(pendingTurn!=this||!isAttachedToWindow()||!hasWindowFocus()||!hasTurn()){stopTurn();return;}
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
        resetDrag();super.onDetachedFromWindow();
    }
}
