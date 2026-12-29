package salve.core;

import android.os.Bundle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import salve.core.identity.IdentityManager;
import salve.core.visual.VisualMemoryRecord;
import salve.core.visual.VisualSemanticRecall;

/** Explicit verified local visual-recall experiment, using existing archived originals and UUIDs. */
final class VisualSemanticDesk {
    private VisualSemanticDesk() {}
    static String retrieve(MotorConversacional motor,String query,long stamp,BooleanSupplier ownerGate) {
        final IdentityManager identity=IdentityManager.get(motor.context);
        BooleanSupplier authorised=()->ownerGate.getAsBoolean() && stamp>0 && identity.privateAccess()
                && identity.session().memoryVerificationStamp(System.currentTimeMillis())==stamp;
        if(!authorised.getAsBoolean())return "Para buscar en mis fotos guardadas necesito una sesion autorizada.";
        BooleanSupplier stop=()->{
            synchronized(motor){if(motor.closed||!motor.conversationForeground)return true;}
            return !motor.isVoiceContextCurrent()||!authorised.getAsBoolean()
                    ||!ContextContinuityDesk.resourcesReady(motor.context)
                    ||(GgufLlm.isInitialized()&&GgufLlm.usesNpu());
        };
        if(stop.getAsBoolean())return "No inicio la busqueda visual por ahora: necesito el chat activo, recursos libres y Hexagon disponible.";
        List<VisualMemoryRecord> records=motor.visualMemories.store.list();
        if(stop.getAsBoolean())return "Busqueda visual detenida.";
        if(records.isEmpty())return "No encuentro fotos guardadas disponibles localmente. No implica que no existan copias en la nube.";
        if(records.size()>VisualSemanticRecall.MAX_IMAGES)return "La cantidad de fotos supera el lote experimental; no puedo asegurar una busqueda completa.";
        String[] ids=new String[records.size()];long[] revisions=new long[ids.length];
        for(int i=0;i<ids.length;i++){ids[i]=records.get(i).id;revisions[i]=records.get(i).revision;}
        motor.estado("Buscando por contenido visual con Hexagon, una foto cada vez.");
        Bundle result=EmbeddingProbeClient.visualRecall(motor.context,query,ids,revisions,stop);
        if(stop.getAsBoolean())return "Busqueda visual detenida.";
        if(result==null)return "No pude completar la busqueda visual local. Mis recuerdos siguen intactos.";
        int scanned=result.getInt("scanned",-1),htp=result.getInt("htp",-1);
        List<VisualSemanticRecall.Hit> hits=VisualSemanticRecall.validate(ids,result.getStringArray("ids"),result.getFloatArray("scores"),scanned,htp);
        if(hits==null)return "La busqueda visual local no termino con evidencia verificable.";
        // Recheck authorisation and current revisions before citing any result. Never auto-open a photo.
        List<VisualSemanticRecall.Hit> current=new ArrayList<>();
        try{for(VisualSemanticRecall.Hit hit:hits){
            if(stop.getAsBoolean())return "Busqueda visual detenida.";
            int index=java.util.Arrays.asList(ids).indexOf(hit.id);
            VisualMemoryRecord record=motor.visualMemories.store.read(hit.id);
            if(record==null||record.revision!=revisions[index])return "El archivo visual cambio durante la consulta; vuelve a buscar.";
            current.add(hit);
        }}catch(Exception unreadable){return "Una foto cambio o no esta disponible; vuelve a buscar.";}
        if(stop.getAsBoolean())return "Busqueda visual detenida.";
        long elapsed=result.getLong("elapsed",-1);
        StringBuilder text=new StringBuilder("Busqueda visual local por Hexagon: ").append(htp).append('/').append(ids.length)
                .append(" fotos con evidencia de proyeccion HTP; examinadas ").append(scanned)
                .append(". Tiempo ms: ").append(Math.max(0,elapsed)).append('.');
        if(htp<ids.length)text.append(" Cobertura incompleta; no equivale a ausencia del recuerdo.");
        if(current.isEmpty())return text.append(" No hay candidatos con evidencia HTP.").toString();
        text.append("\nCandidatas por similitud, sin umbral de certeza calibrado. No identifico personas por parecido ni afirmo que sean la foto buscada.");
        for(int i=0;i<current.size();i++){
            VisualSemanticRecall.Hit hit=current.get(i);
            text.append("\n").append(i+1).append(". Foto ").append(hit.id)
                    .append(" (similitud ").append(String.format(Locale.ROOT,"%.3f",hit.score)).append(").");
        }
        return text.append("\nPara revisar una candidata, escribe muestra la foto seguido de su identificador. No he cambiado ni sincronizado los originales.").toString();
    }
}
