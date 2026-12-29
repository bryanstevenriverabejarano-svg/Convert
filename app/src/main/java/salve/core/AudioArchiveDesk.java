package salve.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.concurrent.TimeUnit;
import android.os.SystemClock;
import salve.core.evaluation.AudioArchiveRecall;
import salve.core.identity.IdentityManager;
import salve.data.db.MemoriaDatabase;
import salve.data.db.SyncEventDao;
import salve.data.db.SyncEventEntity;

/** Owner-scoped, bounded audio query against six existing written journal events. */
final class AudioArchiveDesk {
    private AudioArchiveDesk() {}
    private static AudioArchiveRecall.Source[] read(SyncEventDao dao,BooleanSupplier stop){
        AudioArchiveRecall.Source[] sources=new AudioArchiveRecall.Source[AudioArchiveRecall.COUNT];
        for(int i=0;i<sources.length;i++){
            if(stop.getAsBoolean())return null;
            long at=AudioArchiveRecall.dispatched(i),window=AudioArchiveRecall.WINDOW_MS;
            List<AudioArchiveRecall.Entry> entries=new ArrayList<>();
            for(SyncEventEntity row:dao.exactDiagnosticWindow(AudioArchiveRecall.expected(i),at-window,at+window)){
                if(stop.getAsBoolean())return null;
                entries.add(new AudioArchiveRecall.Entry(row.id,row.createdAt,row.tries,row.payload));
            }
            sources[i]=AudioArchiveRecall.select(i,entries);
        }
        return sources;
    }
    static String retrieve(MotorConversacional motor,long stamp,BooleanSupplier ownerGate){
        final IdentityManager identity=IdentityManager.get(motor.context);
        final long deadline=SystemClock.elapsedRealtime()+TimeUnit.MINUTES.toMillis(2);
        BooleanSupplier stop=()->{
            synchronized(motor){if(motor.closed||!motor.conversationForeground)return true;}
            return !motor.isVoiceContextCurrent()||!ownerGate.getAsBoolean()||stamp<=0||!identity.privateAccess()
                    ||identity.session().memoryVerificationStamp(System.currentTimeMillis())!=stamp
                    ||SystemClock.elapsedRealtime()>=deadline||!ContextContinuityDesk.resourcesReady(motor.context)
                    ||(GgufLlm.isInitialized()&&GgufLlm.usesNpu());
        };
        if(stop.getAsBoolean())return "Prueba de audio no iniciada: sesion, recursos o Hexagon no disponibles.";
        try{
            SyncEventDao dao=MemoriaDatabase.getInstance(motor.context).syncEventDao();
            AudioArchiveRecall.Source[] sources=read(dao,stop);
            if(stop.getAsBoolean())return "Prueba de audio de archivo detenida.";
            if(!AudioArchiveRecall.complete(sources)){
                int found=0;if(sources!=null)for(AudioArchiveRecall.Source s:sources)if(s!=null)found++;
                return "Prueba de audio de archivo: "+found+"/6 fuentes escritas existentes verificadas. No se puntuan fuentes ausentes o ambiguas.";
            }
            String[] actual=new String[sources.length];int synced=0;
            for(int i=0;i<sources.length;i++){actual[i]=sources[i].text;if(sources[i].synced)synced++;}
            motor.estado("Comparando audio sintetico con seis episodios escritos del archivo local.");
            String result=EmbeddingProbeClient.runAudioArchive(motor.context,actual,stop);
            if(stop.getAsBoolean())return "Prueba de audio de archivo detenida.";
            AudioArchiveRecall.Source[] after=read(dao,stop);
            if(stop.getAsBoolean()||!AudioArchiveRecall.complete(after))return "Prueba de audio de archivo: fuentes cambiaron; sin resultado.";
            for(int i=0;i<sources.length;i++)if(sources[i].row!=after[i].row||!sources[i].episode.equals(after[i].episode))return "Prueba de audio de archivo: fuentes cambiaron; sin resultado.";
            return result+" Fuentes escritas locales verificadas: 6/6; marcadas sincronizadas en diario local: "+synced+"/6. No verifica la nube ni audio historico.";
        }catch(RuntimeException unavailable){return "Prueba de audio de archivo no completada; sin puntuacion.";}
    }
}
