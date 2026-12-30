package salve.presentation.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import salve.avatar.AvatarGrowthCatalog;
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
        selected=entry;
        expressions.setStage(entry.stage);
        Bitmap next=null;
        try(InputStream input=getContext().getAssets().open(entry.asset)){
            BitmapFactory.Options opt=new BitmapFactory.Options();
            opt.inSampleSize=1; next=BitmapFactory.decodeStream(input,null,opt);
        }catch(Exception missing){/* no cross-stage substitution */}
        illustration.setImageDrawable(null);
        if(displayed!=null)displayed.recycle();
        displayed=next;
        if(next!=null)illustration.setImageBitmap(next);
        illustration.setContentDescription("Concepto visual: "+entry.label);
        label.setText(entry.label+" · "+entry.milestone+(entry.stage==chronological?" · etapa cronológica":"")
                +(next==null?" · imagen no disponible":" · concepto, no equipado"));
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(displayed==null&&selected!=null)show(selected);
    }
    @Override protected void onDetachedFromWindow(){
        illustration.setImageDrawable(null);
        if(displayed!=null){displayed.recycle();displayed=null;}
        super.onDetachedFromWindow();
    }
}
