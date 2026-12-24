package salve.presentation.ui;

import android.app.Activity;
import android.animation.ValueAnimator;
import android.os.Bundle;
import android.widget.*;
import java.util.EnumMap;
import salve.avatar.ArticulatedPose;
import salve.avatar.ArticulatedPoseView;

/** Explicit posture workshop; saved experiments do not change the conversation avatar. */
public final class AvatarPoseActivity extends Activity {
    private PrivateActivitySession access;
    private boolean allowed(){return access!=null&&access.current();}
    private ArticulatedPose pose=new ArticulatedPose();
    private ArticulatedPoseView preview;
    private ValueAnimator animator;
    private final EnumMap<ArticulatedPose.Joint,SeekBar> sliders=new EnumMap<>(ArticulatedPose.Joint.class);
    private final EnumMap<ArticulatedPose.Joint,TextView> labels=new EnumMap<>(ArticulatedPose.Joint.class);
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);access=new PrivateActivitySession(this);if(!allowed())return;setTitle("Taller de posturas");
        if(state!=null)try{pose=ArticulatedPose.fromJson(state.getString("pose"));}catch(IllegalArgumentException ignored){toast("No se pudo restaurar la postura.");}
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        preview=new ArticulatedPoseView(this);preview.setPose(pose);
        root.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView scroll=new ScrollView(this);LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);controls.setPadding(16,8,16,8);scroll.addView(controls);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView note=new TextView(this);note.setText("Posturas frontales experimentales. Las capas aún necesitan ajustes en uniones y pliegues. Izquierda y derecha corresponden a la pantalla.");controls.addView(note);
        CheckBox joints=new CheckBox(this);joints.setText("Mostrar articulaciones");joints.setOnCheckedChangeListener((b,v)->{if(allowed())preview.showJoints(v);});controls.addView(joints);
        String[] names={"Reposo","Brazos arriba","Saludo","Doblar codos","Flexionar piernas"};
        int index=0;for(ArticulatedPose.Preset preset:ArticulatedPose.Preset.values()) {Button button=new Button(this);button.setText(names[index++]);button.setOnClickListener(v->animateTo(ArticulatedPose.preset(preset)));controls.addView(button);}
        for(ArticulatedPose.Joint joint:ArticulatedPose.Joint.values()) {
            TextView label=new TextView(this);labels.put(joint,label);controls.addView(label);
            SeekBar slider=new SeekBar(this);slider.setMax(joint.max-joint.min);sliders.put(joint,slider);controls.addView(slider);
            slider.setContentDescription(joint.label);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar bar,int value,boolean user){if(user&&allowed()){cancelAnimation();pose=pose.with(joint,value+joint.min);refresh();}}
                public void onStartTrackingTouch(SeekBar bar){cancelAnimation();}
                public void onStopTrackingTouch(SeekBar bar){}
            });
        }
        Button save=new Button(this);save.setText("Guardar postura");save.setOnClickListener(v->{if(!allowed())return;String snapshot=pose.toJson();if(!allowed())return;try{boolean saved=getSharedPreferences("pose_workshop",MODE_PRIVATE).edit().putString("pose",snapshot).commit();toast(saved?"Postura guardada en el taller.":"No se pudo confirmar la postura guardada.");}catch(RuntimeException failure){toast("No se pudo confirmar la postura guardada.");}});controls.addView(save);
        Button load=new Button(this);load.setText("Recuperar postura");load.setOnClickListener(v->{if(!allowed())return;String json;try{json=getSharedPreferences("pose_workshop",MODE_PRIVATE).getString("pose",null);}catch(ClassCastException invalid){toast("La postura guardada no es válida.");return;}if(json==null){toast("Todavía no hay una postura guardada.");return;}try{animateTo(ArticulatedPose.fromJson(json));}catch(IllegalArgumentException error){toast("La postura guardada no es válida.");}});controls.addView(load);
        setContentView(root);refresh();
    }
    private void animateTo(ArticulatedPose target){if(!allowed())return;cancelAnimation();if(android.os.Build.VERSION.SDK_INT>=26&&!ValueAnimator.areAnimatorsEnabled()){pose=target;refresh();return;}ArticulatedPose start=pose;animator=ValueAnimator.ofFloat(0,1);animator.setDuration(550);animator.setInterpolator(new android.view.animation.LinearInterpolator());animator.addUpdateListener(a->{if(!allowed()){cancelAnimation();return;}pose=ArticulatedPose.interpolate(start,target,(float)a.getAnimatedValue());refresh();});animator.start();}
    private void refresh(){if(!allowed()||preview==null)return;preview.setPose(pose);for(ArticulatedPose.Joint joint:sliders.keySet()){int value=Math.round(pose.angle(joint));sliders.get(joint).setProgress(value-joint.min);labels.get(joint).setText(joint.label+": "+value+"°");}}
    private void cancelAnimation(){if(animator!=null){animator.cancel();animator=null;}}
    private void toast(String message){if(allowed())Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}
    @Override protected void onSaveInstanceState(Bundle state){if(allowed())state.putString("pose",pose.toJson());super.onSaveInstanceState(state);}
    @Override protected void onPause(){if(access!=null)access.close();cancelAnimation();finish();super.onPause();}
    @Override protected void onDestroy(){if(access!=null)access.close();cancelAnimation();super.onDestroy();}
    @Override protected void onStop(){cancelAnimation();super.onStop();}
}
