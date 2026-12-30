package salve.core.scene;

import com.google.gson.JsonObject;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import salve.avatar.AvatarExpressionSequence;
import salve.avatar.AvatarGrowthTimeline.Stage;
import salve.avatar.AvatarStageMotionCatalog.Cue;
import salve.core.autonomy.AutonomousToolCommand;
import salve.core.cognition.CognitiveReply;

/** Local, temporary art choice. No biography, user text, tool, or live body state is an input. */
public final class AvatarExpressionChoice {
    private AvatarExpressionChoice() {}
    public static final String GRAMMAR="root ::= ws \"{\" ws \"\\\"expression\\\"\" ws \":\" ws (\"\\\"curious\\\"\" | \"\\\"determined\\\"\" | \"\\\"none\\\"\") ws \"}\" ws\nws ::= [ \\t\\n\\r]*\n";
    public static final class Choice {
        public final CoverScene.Status status;
        public final Stage stage;
        public final Cue cue;
        private Choice(CoverScene.Status status,Stage stage,Cue cue){this.status=status;this.stage=stage;this.cue=cue;}
        public static Choice failure(CoverScene.Status status){
            if(status==null||status==CoverScene.Status.READY)throw new IllegalArgumentException();
            return new Choice(status,null,null);
        }
        public String message(){
            if(status==CoverScene.Status.READY)return cue==null?"Salve eligió no mostrar un gesto.":"Salve eligió esta expresión visual.";
            if(status==CoverScene.Status.INVALID_SCENE)return "La elección del modelo no fue válida; no se ha mostrado otro gesto.";
            if(status==CoverScene.Status.MODEL_NOT_RESIDENT)return "El modelo local no está activo. Habla con Salve y vuelve a intentar.";
            if(status==CoverScene.Status.HOT||status==CoverScene.Status.LOW_MEMORY)return "Pausa por temperatura o memoria; ningún gesto sustituido.";
            return "No se obtuvo una elección del modelo local. Puedes elegir un gesto manualmente.";
        }
    }
    public static Choice propose(Stage stage,BooleanSupplier current,BiFunction<String,String,CoverScene.ModelOutput> resident){
        if(stage==null||current==null||resident==null)return Choice.failure(CoverScene.Status.BAD_REQUEST);
        if(!current.getAsBoolean())return Choice.failure(CoverScene.Status.CANCELLED);
        // The stage is an enum selected in a public visual gallery, not a human age or private history.
        String prompt="Escena artística temporal de la galería, etapa "+stage.name()+". Elige por tu criterio cuál de estas dos expresiones visuales prefieres mostrar ahora: curious (curiosidad), determined (ceño/determinación), o none (no mostrar ninguna). No se trata de afirmar un sentimiento real. Devuelve sólo {\"expression\":\"curious\"}, {\"expression\":\"determined\"} o {\"expression\":\"none\"}; la elección es tuya. No cambies el cuerpo ni la etapa.";
        CoverScene.ModelOutput output=resident.apply(prompt,GRAMMAR);
        if(!current.getAsBoolean())return Choice.failure(CoverScene.Status.CANCELLED);
        if(output==null)return Choice.failure(CoverScene.Status.NO_RESPONSE);
        if(output.status!=CoverScene.Status.READY)return Choice.failure(output.status);
        try{
            JsonObject data=AutonomousToolCommand.parseObject(output.textForValidation());
            CognitiveReply.fields(data,"expression");
            String value=CognitiveReply.string(data,"expression");
            Cue cue;
            switch(value){case "none":return new Choice(CoverScene.Status.READY,stage,null);
                case "curious":cue=Cue.CURIOUS;break;
                case "determined":cue=Cue.ANGRY;break;
                default:return Choice.failure(CoverScene.Status.INVALID_SCENE);}
            if(AvatarExpressionSequence.find(stage,cue)==null)return Choice.failure(CoverScene.Status.INVALID_SCENE);
            return new Choice(CoverScene.Status.READY,stage,cue);
        }catch(RuntimeException invalid){return Choice.failure(CoverScene.Status.INVALID_SCENE);}
    }
}
