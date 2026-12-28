package salve.presentation.ui;

import android.content.Context;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import salve.core.scene.ObjectLab;
import salve.core.scene.ObjectLabActionModel;
import salve.core.scene.LabEarCommandAdmission;

/** Temporary object laboratory: native renderer consumes receipts from the pure engine. */
final class ObjectLabCard extends LinearLayout {
    private final ObjectLab.Engine engine;
    private final Map<String,java.util.List<double[]>> assets=new LinkedHashMap<>();
    private final BooleanSupplier current;
    interface Planner {
        void propose(ObjectLabActionModel.Prepared prepared,BooleanSupplier active,java.util.function.Consumer<ObjectLabActionModel.Proposal> completed);
    }
    private final TextView status,objects,modelStatus,earStatus;
    private final Button earsButton,confirmEarButton,discardEarButton;
    private final LabDirectEarControls directEars;
    private LabEarCommandAdmission.Proposal heardProposal;
    private final java.util.concurrent.atomic.AtomicInteger modelFlights=new java.util.concurrent.atomic.AtomicInteger();
    private final Surface surface;
    private final Planner planner;
    private volatile boolean closed;
    private volatile long requestGeneration;
    private String lastTouchedId;
    ObjectLabCard(Activity context,ObjectLab.Spec spec,BooleanSupplier current,boolean imported,long ownerStamp,Planner planner,Runnable dismiss) {
        super(context);this.current=current;this.planner=planner;
        engine=new ObjectLab.Engine(spec,current);
        for(ObjectLab.Asset asset:spec.assets())assets.put(asset.id,asset.paths());
        setOrientation(VERTICAL);setPadding(dp(12),dp(10),dp(12),dp(10));setBackgroundColor(0xFF132D43);
        setSaveEnabled(false);setSaveFromParentEnabled(false);
        TextView title=new TextView(context);title.setText("Laboratorio de objetos · temporal");title.setTextColor(Color.WHITE);title.setTextSize(17);addView(title);
        TextView description=new TextView(context);
        description.setText(imported?"Copia de los trazos del dibujo seleccionado. La colocación inicial la hace el motor; no modifica el original."
                :"Figuras propuestas por el modelo local; reglas opcionales si se validan. Dibujo y movimientos comprobados por el motor.");
        description.setTextColor(0xFFDCEAFF);addView(description);
        surface=new Surface(context);addView(surface,new LayoutParams(-1,dp(300)));
        status=new TextView(context);status.setTextColor(Color.WHITE);status.setText("Toca o arrastra una figura; el motor verificará la acción.");addView(status);
        objects=new TextView(context);objects.setTextColor(0xFFDCEAFF);objects.setTextSize(12);addView(objects);
        modelStatus=new TextView(context);modelStatus.setTextColor(0xFFB7E5FF);
        modelStatus.setText("Arrastra con el dedo o pide en el chat: «gira», «mueve el círculo a la derecha», «agranda el dibujo».");addView(modelStatus);
        earStatus=new TextView(context);earStatus.setTextColor(0xFFDCEAFF);earStatus.setText("Oídos directos: una frase, revisa lo oído y confirma.");
        addView(earStatus);
        earsButton=new Button(context);earsButton.setText("Oídos de Salve · laboratorio");earsButton.setOnClickListener(v->openDirectEars());addView(earsButton);
        confirmEarButton=new Button(context);confirmEarButton.setText("Usar frase escuchada");confirmEarButton.setVisibility(GONE);
        confirmEarButton.setOnClickListener(v->confirmEar());addView(confirmEarButton);
        discardEarButton=new Button(context);discardEarButton.setText("Descartar frase");discardEarButton.setVisibility(GONE);
        discardEarButton.setOnClickListener(v->{clearEarProposal();earStatus.setText("Frase descartada; no se aplicó nada.");});addView(discardEarButton);
        directEars=new LabDirectEarControls(context,ownerStamp,
                ()->!closed&&current.getAsBoolean()&&isAttachedToWindow(),
                new LabDirectEarControls.View(){
                    @Override public void status(String button,String message){
                        if(closed||!current.getAsBoolean())return;earsButton.setText(button);earStatus.setText(message);
                    }
                    @Override public void propose(LabEarCommandAdmission.Proposal proposal){
                        if(!allowed()||proposal==null)return;
                        clearEarProposal();heardProposal=proposal;
                        earStatus.setText("Oí: «"+proposal.heard+"». "+proposal.backend+". "+proposal.message()
                            +(proposal.confirmable()?" Objeto: "+proposal.targetId()+".":""));
                        if(proposal.confirmable())confirmEarButton.setVisibility(VISIBLE);
                        discardEarButton.setVisibility(VISIBLE);
                    }
                });
        Button close=new Button(context);close.setText("Cerrar laboratorio");close.setOnClickListener(v->{close();dismiss.run();});addView(close);
        refresh();
    }
    /** Explicit single-frase direct ears, also used by the chat's existing Hablar button. */
    void openDirectEars(){
        if(!allowed())return;
        if(!directEars.busy()){
            if(modelFlights.get()>0){earStatus.setText("Espera a que termine la propuesta actual. No abrí el micrófono.");return;}
            clearEarProposal();
        }
        directEars.click(engine.state(),lastTouchedId);
    }
    private void clearEarProposal(){
        if(heardProposal!=null){heardProposal.discard();heardProposal=null;}
        confirmEarButton.setVisibility(GONE);discardEarButton.setVisibility(GONE);
    }
    private void confirmEar(){
        if(!allowed()||directEars.busy()||modelFlights.get()>0||heardProposal==null)return;
        LabEarCommandAdmission.Proposal proposal=heardProposal;
        heardProposal=null;confirmEarButton.setVisibility(GONE);discardEarButton.setVisibility(GONE);
        ObjectLabActionModel.Preparation ready=proposal.confirm(engine.state(),()->!closed&&current.getAsBoolean());
        if(ready==null||ready.prepared==null){
            earStatus.setText(ready==null?"La frase ya no está disponible; no se aplicó nada.":ready.message());return;
        }
        if(planner==null){earStatus.setText("No hay adaptador local para proponer el movimiento.");return;}
        earStatus.setText("Frase confirmada: «"+proposal.heard+"». No se guarda.");
        submit(++requestGeneration,ready.prepared,false);
    }
    /** A recognized natural turn stays in this card; the ordinary conversation never receives its input. */
    boolean requestNatural(String text){
        if(!ObjectLabActionModel.requested(text))return false;
        if(!allowed())return true;
        if(directEars.busy()){
            directEars.cancel();clearEarProposal();modelStatus.setText("Cancelé la escucha; espera la limpieza y vuelve a pedir el movimiento.");return true;
        }
        clearEarProposal();
        long token=++requestGeneration;
        ObjectLabActionModel.Preparation ready=ObjectLabActionModel.prepare(text,engine.state(),lastTouchedId);
        if(ready.prepared==null){modelStatus.setText(ready.message());return true;}
        if(planner==null){modelStatus.setText("No hay adaptador local para proponer el movimiento.");return true;}
        submit(token,ready.prepared,false);return true;
    }
    private void submit(long token,ObjectLabActionModel.Prepared prepared,boolean replanned){
        if(!allowed()||requestGeneration!=token)return;
        modelStatus.setText(replanned?"La escena cambió. Salve está replanteando una vez…":"Salve está proponiendo el movimiento. Puedes seguir arrastrando.");
        BooleanSupplier active=()->!closed&&requestGeneration==token&&current.getAsBoolean();
        java.util.concurrent.atomic.AtomicBoolean received=new java.util.concurrent.atomic.AtomicBoolean();
        modelFlights.incrementAndGet();
        try{planner.propose(prepared,active,result->{
            if(!received.compareAndSet(false,true))return;
            boolean posted=post(()->{
                try{
                    if(!allowed()||requestGeneration!=token)return;
                    if(result==null||result.action==null){modelStatus.setText(result==null?"Salve no devolvió una propuesta.":result.message());return;}
                    ObjectLab.Receipt receipt=engine.applyModel(prepared.revision,java.util.Collections.singletonList(result.action));
                    if(receipt.outcome==ObjectLab.Outcome.STALE&&!replanned){
                        ObjectLabActionModel.Preparation retry=ObjectLabActionModel.reprepare(prepared,engine.state());
                        if(retry.prepared==null){modelStatus.setText("La escena cambió y no se aplicó la propuesta anterior. "+retry.message());return;}
                        submit(token,retry.prepared,true);return;
                    }
                    if(receipt.outcome==ObjectLab.Outcome.STALE){
                        modelStatus.setText("La escena volvió a cambiar. No se sobrescribió tu movimiento; vuelve a pedírmelo.");return;
                    }
                    display(receipt);
                    if(receipt.outcome==ObjectLab.Outcome.APPLIED)
                        modelStatus.setText("Salve propuso "+result.action.op+" sobre "+result.action.id+". El motor confirmó la revisión #"+receipt.revision+".");
                    else if(receipt.outcome==ObjectLab.Outcome.INVALID)
                        modelStatus.setText("El motor rechazó la propuesta geométrica de Salve. Nada cambió.");
                }finally{modelFlights.decrementAndGet();}
            });
            if(!posted)modelFlights.decrementAndGet();
        });}catch(RuntimeException failure){
            if(received.compareAndSet(false,true)){
                modelFlights.decrementAndGet();
                if(allowed()&&requestGeneration==token)modelStatus.setText("No pude pedir una propuesta local.");
            }
        }
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private boolean allowed(){if(closed)return false;if(!current.getAsBoolean()){close();return false;}return true;}
    private void refresh(){
        if(!allowed())return;
        StringBuilder text=new StringBuilder("Objetos (ID · posición · giro · escala):");
        for(ObjectLab.Node node:engine.snapshot()){
            text.append("\n").append(node.id).append(" · ").append(node.x).append(", ").append(node.y).append(" · ")
                    .append(node.rotation).append("° · ").append(node.scale).append(node.visible?"":" · oculto");
        }
        objects.setText(text);surface.invalidate();
    }
    private void display(ObjectLab.Receipt receipt){
        if(!allowed())return;
        switch(receipt.outcome){
            case APPLIED:
                StringBuilder changes=new StringBuilder("Verificado #").append(receipt.revision);
                if(receipt.origin==ObjectLab.Origin.USER_GESTURE){changes.append(" · Tu gesto");if(receipt.target!=null)lastTouchedId=receipt.target;}
                else if(receipt.origin==ObjectLab.Origin.MODEL_COMMAND)changes.append(" · Propuesta de Salve");
                else changes.append(" · Orden local");
                for(ObjectLab.Effect effect:receipt.effects)if(effect.origin==ObjectLab.Origin.RULE)changes.append("\nRegla de la escena: ").append(effect.op).append(' ').append(effect.id);
                if(receipt.target!=null)changes.append(" · ").append(receipt.target).append(" · ").append(receipt.gesture);
                Map<String,ObjectLab.Node> before=new LinkedHashMap<>();for(ObjectLab.Node n:receipt.before)before.put(n.id,n);
                boolean changed=false;
                for(ObjectLab.Node n:receipt.after){
                    ObjectLab.Node old=before.remove(n.id);
                    if(old==null){changes.append("\nCreado: ").append(n.id);changed=true;continue;}
                    if(!old.describe().equals(n.describe())){
                        changes.append("\n").append(n.id).append(": ").append(old.x).append(",").append(old.y).append(" → ")
                            .append(n.x).append(",").append(n.y).append(" · giro ").append(n.rotation).append("° · escala ").append(n.scale).append(n.visible?"":" · oculto");changed=true;
                    }
                }
                for(String id:before.keySet()){changes.append("\nQuitado del escenario: ").append(id);changed=true;}
                if(!changed)changes.append("\nSin cambio geométrico; gesto observado.");
                status.setText(changes);break;
            case MISS:status.setText("No hay figura visible en ese punto.");break;
            case STALE:status.setText("Escena actualizada; repite el gesto.");break;
            case INVALID:status.setText("Movimiento rechazado: coordenadas, figura o límites inválidos. Nada cambió.");break;
            default:close();return;
        }
        refresh();
    }
    void close(){
        if(closed)return;closed=true;requestGeneration++;directEars.close();clearEarProposal();engine.close();assets.clear();lastTouchedId=null;objects.setText("");status.setText("");modelStatus.setText("");earStatus.setText("");removeAllViews();
    }
    private final class Surface extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private int downX,downY;private long revision;private boolean touching;
        Surface(Context ctx){super(ctx);setSaveEnabled(false);setContentDescription("Lienzo de objetos. Toca o arrastra. También puedes pedir movimientos a Salve por chat.");}
        private float side(){return Math.min(getWidth(),getHeight());}
        private float offsetX(){return (getWidth()-side())/2f;}
        private float offsetY(){return (getHeight()-side())/2f;}
        private boolean inside(float x,float y){return side()>0&&x>=offsetX()&&y>=offsetY()&&x<=offsetX()+side()&&y<=offsetY()+side();}
        private int wx(float x){return Math.round((x-offsetX())*ObjectLab.WORLD/side());}
        private int wy(float y){return Math.round((y-offsetY())*ObjectLab.WORLD/side());}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);if(closed||!current.getAsBoolean())return;
            canvas.save();canvas.translate(offsetX(),offsetY());canvas.scale(side()/ObjectLab.WORLD,side()/ObjectLab.WORLD);
            paint.setColor(0xFF081C2C);canvas.drawRect(0,0,ObjectLab.WORLD,ObjectLab.WORLD,paint);canvas.clipRect(0,0,ObjectLab.WORLD,ObjectLab.WORLD);
            paint.setColor(0xFF294055);paint.setStrokeWidth(1);
            for(int i=100;i<1000;i+=100){canvas.drawLine(i,0,i,1000,paint);canvas.drawLine(0,i,1000,i,paint);}
            for(ObjectLab.Node node:engine.snapshot()){
                if(!node.visible)continue;
                canvas.save();canvas.translate(node.x,node.y);canvas.rotate(node.rotation);canvas.scale(node.scale,node.scale);
                paint.setColor(color(node.color));paint.setStyle(Paint.Style.FILL);
                switch(node.shape){
                    case CIRCLE:canvas.drawCircle(0,0,1,paint);break;
                    case RECT:canvas.drawRect(-1,-1,1,1,paint);break;
                    case TRIANGLE:Path triangle=new Path();triangle.moveTo(0,-1);triangle.lineTo(1,1);triangle.lineTo(-1,1);triangle.close();canvas.drawPath(triangle,paint);break;
                    case PATH:
                        java.util.List<double[]> paths=assets.get(node.assetId);if(paths==null)break;
                        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(.02f,3f/node.scale));
                        for(double[] coordinates:paths){Path p=new Path();p.moveTo((float)coordinates[0],(float)coordinates[1]);
                            for(int i=2;i<coordinates.length;i+=2)p.lineTo((float)coordinates[i],(float)coordinates[i+1]);canvas.drawPath(p,paint);}
                        paint.setStyle(Paint.Style.FILL);break;
                }
                canvas.restore();paint.setColor(Color.BLACK);paint.setTextSize(32);paint.setTextAlign(Paint.Align.CENTER);
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(4);canvas.drawText(node.id,node.x,node.y,paint);
                paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);canvas.drawText(node.id,node.x,node.y,paint);
            }
            canvas.restore();
        }
        private int color(ObjectLab.Color c){
            switch(c){case BLUE:return 0xFF48BDF1;case WHITE:return 0xFFEAF2FA;case GREEN:return 0xFF75D99D;
                case RED:return 0xFFFF775C;case YELLOW:return 0xFFFFD35F;default:return 0xFF95A6BA;}
        }
        @Override public boolean onTouchEvent(MotionEvent event){
            if(!allowed())return false;
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    if(!inside(event.getX(),event.getY()))return false;
                    touching=true;downX=wx(event.getX());downY=wy(event.getY());revision=engine.revision();
                    if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);return true;
                case MotionEvent.ACTION_MOVE:return touching;
                case MotionEvent.ACTION_CANCEL:touching=false;if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);return true;
                case MotionEvent.ACTION_UP:
                    if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
                    if(!touching)return false;touching=false;
                    if(!inside(event.getX(),event.getY())){status.setText("Gesto fuera del lienzo; nada cambió.");return true;}
                    int x=wx(event.getX()),y=wy(event.getY());
                    ObjectLab.Gesture gesture=Math.hypot(x-downX,y-downY)>25?ObjectLab.Gesture.DRAG:ObjectLab.Gesture.TAP;
                    display(engine.touch(revision,gesture,downX,downY,x,y));performClick();return true;
                default:return false;
            }
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
