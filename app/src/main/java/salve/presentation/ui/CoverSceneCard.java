package salve.presentation.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.BooleanSupplier;
import salve.core.scene.CoverScene;

/** Native temporary card; scene values come from the validated model spec, visuals from this renderer. */
final class CoverSceneCard extends LinearLayout {
    private final CoverScene.Game game;
    private final BooleanSupplier current;
    private final TextView status;
    private final Button start;
    private final LinearLayout choices;
    private final Surface surface;
    private ValueAnimator animator;
    private CoverScene.Swap moving;
    private float progress;
    private boolean closed;
    CoverSceneCard(Context context,CoverScene.Spec spec,BooleanSupplier current,Runnable dismiss) {
        super(context); this.current=current;game=new CoverScene.Game(spec);
        setOrientation(VERTICAL);setPadding(dp(12),dp(10),dp(12),dp(10));setBackgroundColor(0xFF132D43);
        setSaveEnabled(false);setSaveFromParentEnabled(false);
        TextView title=new TextView(context);title.setText("Escena interactiva temporal · propuesta local");title.setTextColor(Color.WHITE);title.setTextSize(17);addView(title);
        TextView label=new TextView(context);label.setText("Posiciones e intercambios propuestos por el modelo; figuras del motor gráfico nativo. No se guarda.");label.setTextColor(0xFFDCEAFF);addView(label);
        status=new TextView(context);status.setTextColor(Color.WHITE);status.setText("Observa dónde está el objeto y empieza la mezcla.");addView(status);
        surface=new Surface(context);addView(surface,new LayoutParams(-1,dp(195)));
        start=new Button(context);start.setText("Mezclar vasos");start.setOnClickListener(v->{
            if(!allowed()||!game.start())return;
            start.setEnabled(false);status.setText("Mezclando…");surface.invalidate();advance();
        });addView(start);
        choices=new LinearLayout(context);choices.setOrientation(HORIZONTAL);choices.setVisibility(GONE);addView(choices);
        for(int i=0;i<game.count();i++){
            final int slot=i; Button b=new Button(context);b.setText(String.valueOf(i+1));
            b.setContentDescription("Elegir posición "+(i+1));b.setOnClickListener(v->choose(slot));choices.addView(b,new LayoutParams(0,-2,1));
        }
        Button close=new Button(context);close.setText("Cerrar escena");close.setOnClickListener(v->{close();dismiss.run();});addView(close);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private boolean allowed(){if(closed)return false;if(!current.getAsBoolean()){close();return false;}return true;}
    private void advance(){
        if(!allowed())return;
        if(game.phase()==CoverScene.Phase.GUESS){status.setText("¿Dónde está? Toca un vaso o su número.");choices.setVisibility(VISIBLE);surface.invalidate();return;}
        moving=game.next();if(moving==null){close();return;}
        animator=ValueAnimator.ofFloat(0f,1f);animator.setDuration(650);
        animator.addUpdateListener(a->{if(!allowed())return;progress=(float)a.getAnimatedValue();surface.invalidate();});
        final CoverScene.Swap expected=moving;
        animator.addListener(new android.animation.AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(android.animation.Animator a){
                if(!allowed()||!game.completeSwap(expected))return;
                moving=null;progress=0;animator=null;surface.invalidate();postDelayed(()->advance(),100);
            }
        });animator.start();
    }
    private void choose(int slot){
        if(!allowed())return;
        Boolean correct=game.guess(slot);if(correct==null)return;
        choices.setVisibility(GONE);
        status.setText((correct?"¡Correcto!":"No era ese.")+" El objeto estaba en la posición "+(game.visibleItemSlot()+1)+".");
        surface.invalidate();
    }
    void close(){
        if(closed)return;closed=true;game.close();ValueAnimator a=animator;animator=null;moving=null;
        if(a!=null){a.removeAllListeners();a.removeAllUpdateListeners();a.cancel();}
        removeAllViews();
    }
    private final class Surface extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Surface(Context ctx){super(ctx);setSaveEnabled(false);setContentDescription("Escena de vasos. Botones numerados disponibles para elegir después de la mezcla.");}
        private float x(int slot){return getWidth()*game.x(slot)/100f;}
        private float radius(){return Math.min(dp(30),getWidth()*.063f);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);if(closed)return;
            float y=getHeight()*.61f,r=radius();
            paint.setColor(0xFF35536A);c.drawLine(0,y+r*1.12f,getWidth(),y+r*1.12f,paint);
            int visible=game.visibleItemSlot();
            if(visible>=0){
                float at=x(visible);
                paint.setColor(game.item()==CoverScene.Item.APPLE?0xFFFF5B56:0xFF56DBFF);
                c.drawCircle(at,y+r*.49f,r*.33f,paint);
                if(game.item()==CoverScene.Item.APPLE){paint.setColor(0xFF91C66C);c.drawLine(at,y+r*.19f,at+r*.13f,y+r*.02f,paint);}
            }
            for(int slot=0;slot<game.count();slot++){
                float xx=x(slot),yy=y;
                if(moving!=null){
                    int a=moving.firstSlot,b=moving.secondSlot;
                    if(slot==a||slot==b){
                        xx+=(x(slot==a?b:a)-xx)*progress;
                        yy+=(slot==a?-1:1)*r*.9f*(float)Math.sin(progress*Math.PI);
                    }
                }
                if(slot==visible)yy-=r*1.22f;
                paint.setColor(0xFFDBE6F3);Path p=new Path();p.moveTo(xx-r*.57f,yy-r);p.lineTo(xx+r*.57f,yy-r);
                p.lineTo(xx+r*.88f,yy+r*.67f);p.lineTo(xx-r*.88f,yy+r*.67f);p.close();c.drawPath(p,paint);
                paint.setColor(0xFF6685A6);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));c.drawPath(p,paint);paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);paint.setTextSize(dp(14));paint.setTextAlign(Paint.Align.CENTER);c.drawText(String.valueOf(slot+1),x(slot),y+r*1.65f,paint);
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(closed||game.phase()!=CoverScene.Phase.GUESS)return false;
            if(e.getAction()==MotionEvent.ACTION_UP){
                float y=getHeight()*.61f,r=radius();
                if(Math.abs(e.getY()-y)<=r*1.1f){
                    for(int i=0;i<game.count();i++)if(Math.abs(e.getX()-x(i))<=r){choose(i);performClick();break;}
                }return true;
            }
            return e.getAction()==MotionEvent.ACTION_DOWN;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
