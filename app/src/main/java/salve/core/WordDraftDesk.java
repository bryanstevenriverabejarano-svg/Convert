package salve.core;

import android.os.SystemClock;
import salve.avatar.AvatarMotionProtocol;
import salve.core.reports.WordWorkshop;
import salve.core.identity.IdentityManager;

/** Only the local model drafts. Only a separate user confirmation writes a real file. */
final class WordDraftDesk {
    private static final long TTL_MS = 3 * 60_000L;
    private final MotorConversacional motor;
    private WordWorkshop.Draft pending;
    private long ownerStamp, expires;

    WordDraftDesk(MotorConversacional motor) { this.motor=motor; }

    private long stamp() {
        IdentityManager identity=IdentityManager.get(motor.context);
        return !motor.closed && motor.conversationForeground && motor.creatorSide() && identity.privateAccess()
                ? identity.session().memoryVerificationStamp(System.currentTimeMillis()) : 0L;
    }

    private void reply(String text) {
        motor.deliverResponse(text, AvatarMotionProtocol.parse(""), false, true, true);
    }

    void propose(String brief, boolean fromVoice, long dispatchStamp) {
        long initial=stamp();
        if(fromVoice) {
            reply("Pídeme el informe Word por escrito en el chat para revisar el texto y confirmar el archivo.");
            return;
        }
        if(initial<=0||dispatchStamp!=initial) {
            reply("Necesito que verifiques tu identidad antes de preparar y guardar un archivo privado.");
            return;
        }
        pending=null;
        if(motor.wordDraftListener==null||motor.wordReceiptListener==null) {
            reply("Abre el chat de Salve para revisar y guardar el informe."); return;
        }
        String literal=WordWorkshop.literal(brief);
        if(literal!=null) {
            try { present(WordWorkshop.exact(literal),initial); }
            catch(IllegalArgumentException invalid) { reply("No pude preparar ese texto literal. No he creado ningún archivo."); }
            return;
        }
        if(brief.length()>1500) {
            reply("El encargo es demasiado largo para redactarlo de forma segura en una sola pasada. Puedes dividirlo o pedir un Word con este texto: [texto literal].");
            return;
        }
        if(motor.llm==null||DeviceModelMemory.severeHeat(motor.context)) {
            reply("El modelo local no está preparado o el dispositivo necesita enfriarse. No he creado ningún archivo.");
            return;
        }
        String feedback="";
        for(int attempt=0;attempt<2;attempt++) {
            if(stamp()!=initial||!motor.isVoiceContextCurrent()||DeviceModelMemory.severeHeat(motor.context)) break;
            motor.estado(attempt==0?"Escribiendo un informe Word local…":"Corrigiendo la estructura Word…");
            ModelResult result=motor.llm.generateLocalResult(WordWorkshop.prompt(brief,feedback), SalveLLM.Role.CREADOR,null);
            if(stamp()!=initial||!motor.isVoiceContextCurrent()) return;
            if(result==null||!result.isSuccess()) break;
            try {
                present(WordWorkshop.model(result.getText()),initial);
                return;
            } catch(IllegalArgumentException invalid) {
                // Validation exceptions are fixed diagnostic labels, never untrusted source.
                feedback=invalid.getMessage();
            }
        }
        reply("No conseguí una estructura Word estática válida. No he creado ningún archivo.");
    }

    private void present(WordWorkshop.Draft draft,long initial) {
        if(stamp()!=initial||!motor.isVoiceContextCurrent()) return;
        pending=draft; ownerStamp=initial; expires=SystemClock.elapsedRealtime()+TTL_MS;
        reply("He preparado un borrador de Word. No he escrito ningún archivo. Revisa el texto y confirma Guardar si quieres crearlo.");
        java.util.function.BiConsumer<WordWorkshop.Draft,Long> listener=motor.wordDraftListener;
        if(listener!=null) listener.accept(draft,initial);
    }

    /** Called only by the explicit confirmation button in Salve's chat dialog. */
    void confirm(String id) {
        WordWorkshop.Draft draft=pending;
        if(draft==null||!draft.id.equals(id)) return;
        pending=null; // one shot, even on a failed or revoked confirmation
        if(ownerStamp<=0||stamp()!=ownerStamp||SystemClock.elapsedRealtime()>expires) {
            reply("La confirmación ya no está vigente. No he creado el archivo."); return;
        }
        try {
            WordWorkshop.Receipt receipt=WordWorkshop.write(motor.context.getFilesDir(),draft,()->stamp()==ownerStamp && SystemClock.elapsedRealtime()<=expires);
            // Do not publish a private attachment if the owner left while writing.
            if(stamp()!=ownerStamp) return;
            java.util.function.BiConsumer<WordWorkshop.Receipt,Long> listener=motor.wordReceiptListener;
            if(listener!=null) listener.accept(receipt,ownerStamp);
            else reply("El archivo local se escribió y comprobó, pero el chat ya no puede adjuntarlo.");
        } catch(java.io.IOException|RuntimeException failed) {
            reply("No pude comprobar la escritura del archivo Word. No lo doy por guardado.");
        }
    }

    void list(boolean fromVoice,long dispatchStamp) {
        long initial=stamp();
        if(fromVoice||initial<=0||initial!=dispatchStamp) {
            reply("Abre el chat y verifica tu identidad para consultar tus archivos Word privados."); return;
        }
        try {
            java.util.List<WordWorkshop.Receipt> receipts=WordWorkshop.list(motor.context.getFilesDir());
            if(receipts.isEmpty()) { reply("No encontré archivos Word válidos guardados en el taller."); return; }
            java.util.function.BiConsumer<WordWorkshop.Receipt,Long> listener=motor.wordReceiptListener;
            if(listener==null) { reply("Abre el chat para acceder a los archivos Word."); return; }
            for(WordWorkshop.Receipt receipt:receipts) {
                if(stamp()!=initial) return;
                listener.accept(receipt,initial);
            }
        } catch(java.io.IOException|RuntimeException failed) { reply("No pude consultar los archivos Word locales."); }
    }

    void discard(String id) {
        if(pending!=null&&pending.id.equals(id)) pending=null;
    }
}
