package salve.core.scene;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import salve.core.voice.AudioProjectorPolicy;
import salve.core.voice.EarMode;

/** Speech presence and an actual native receipt are not confidence in the recognized words.
 * A local lab request is offered for explicit confirmation, never sent to ordinary chat. */
public final class LabEarCommandAdmission {
    public static final class Proposal {
        public final String heard, backend;
        public final ObjectLabActionModel.Admission admission;
        private final ObjectLabActionModel.Prepared prepared;
        private final AtomicBoolean consumed=new AtomicBoolean();
        private Proposal(String heard,String backend,ObjectLabActionModel.Preparation ready){
            this.heard=heard;this.backend=backend;this.admission=ready.status;this.prepared=ready.prepared;
        }
        public boolean confirmable(){return prepared!=null&&!consumed.get();}
        public String targetId(){return prepared==null?"":prepared.targetId;}
        public long capturedRevision(){return prepared==null?-1L:prepared.revision;}
        public String message(){
            switch(admission){
                case AMBIGUOUS:return "Hay más de una figura posible. Toca la que quieres y vuelve a decir la orden.";
                case NOT_FOUND:return "No encuentro esa figura visible. No se aplicó nada.";
                case NO_ROOM:return "No hay un movimiento seguro disponible. No se aplicó nada.";
                case CLOSED:return "El laboratorio ya no está disponible.";
                case BAD_REQUEST:return "No reconocí una orden sencilla de este laboratorio. No se aplicó nada.";
                default:return "Comprueba la frase que oí antes de pedir el movimiento.";
            }
        }
        /**
         * A recognized command is consumed at most once. Keep its exact intended object, but
         * reprepare from the current revision if a finger gesture happened during capture.
         * No stale coordinate overwrite and no automatic target reselection.
         */
        public ObjectLabActionModel.Preparation confirm(ObjectLab.Snapshot current,BooleanSupplier authorized){
            if(prepared==null||!consumed.compareAndSet(false,true)||!authorized.getAsBoolean())return null;
            ObjectLabActionModel.Preparation ready=ObjectLabActionModel.reprepare(prepared,current);
            return authorized.getAsBoolean()?ready:null;
        }
        public void discard(){consumed.set(true);}
    }
    private LabEarCommandAdmission(){}
    public static Proposal propose(EarMode.Heard heard,ObjectLab.Snapshot captured,String lastTouched){
        if(heard==null||captured==null||heard.speechPresence==null||!heard.speechPresence.allowsSpeech()||!heard.dispatchable())return null;
        String expected="NPU Hexagon; "+AudioProjectorPolicy.BF16_RECEIPT+"; proyector ";
        String route;
        if((expected+"OpenCL Adreno").equals(heard.receipt))route="NPU Hexagon (texto) · BF16 Adreno (audio)";
        else if((expected+"CPU").equals(heard.receipt))route="NPU Hexagon (texto) · BF16 CPU (audio)";
        else return null;
        if(heard.text.length()>160||!ObjectLabActionModel.requested(heard.text))return null;
        ObjectLabActionModel.Preparation ready=ObjectLabActionModel.prepare(heard.text,captured,lastTouched);
        // Do not display unrelated or malformed speech from a private moment.
        if(ready.status==ObjectLabActionModel.Admission.BAD_REQUEST)return null;
        return new Proposal(heard.text,route,ready);
    }
}
