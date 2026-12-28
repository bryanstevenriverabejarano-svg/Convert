package salve.core;

import android.os.SystemClock;
import salve.avatar.AvatarMotionProtocol;
import salve.core.reports.ExcelWorkshop;
import salve.core.identity.IdentityManager;

/** Only the local model drafts. Only a separate user confirmation writes a real file. */
final class ExcelDraftDesk {
    private static final long TTL_MS = 3 * 60_000L;
    private final MotorConversacional motor;
    private ExcelWorkshop.Draft pending;
    private long ownerStamp, expires;

    ExcelDraftDesk(MotorConversacional motor) { this.motor=motor; }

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
            reply("Pídeme la tabla Excel por escrito en el chat para revisar el texto y confirmar el archivo.");
            return;
        }
        if(initial<=0||dispatchStamp!=initial) {
            reply("Necesito que verifiques tu identidad antes de preparar y guardar un archivo privado.");
            return;
        }
        pending=null;
        if(motor.excelDraftListener==null||motor.excelReceiptListener==null) {
            reply("Abre el chat de Salve para revisar y guardar la tabla."); return;
        }
        String literal=ExcelWorkshop.literal(brief);
        if(literal!=null) {
            try { present(ExcelWorkshop.exact(literal),initial); }
            catch(IllegalArgumentException invalid) { reply("No pude preparar una tabla rectangular con este texto literal. Separa las columnas con ; y usa el mismo número de columnas por fila. No he creado ningún archivo."); }
            return;
        }
        if(brief.length()>1500) {
            reply("El encargo es demasiado largo para redactarlo de forma segura en una sola pasada. Puedes dividirlo o pedir un Excel con esta tabla: [filas separadas por ;].");
            return;
        }
        if(motor.llm==null||DeviceModelMemory.severeHeat(motor.context)) {
            reply("El modelo local no está preparado o el dispositivo necesita enfriarse. No he creado ningún archivo.");
            return;
        }
        String feedback="";
        for(int attempt=0;attempt<2;attempt++) {
            if(stamp()!=initial||!motor.isVoiceContextCurrent()||DeviceModelMemory.severeHeat(motor.context)) break;
            motor.estado(attempt==0?"Escribiendo una tabla Excel local…":"Corrigiendo la estructura Excel…");
            ModelResult result=motor.llm.generateLocalResult(ExcelWorkshop.prompt(brief,feedback), SalveLLM.Role.CREADOR,null);
            if(stamp()!=initial||!motor.isVoiceContextCurrent()) return;
            if(result==null||!result.isSuccess()) break;
            try {
                present(ExcelWorkshop.model(result.getText()),initial);
                return;
            } catch(IllegalArgumentException invalid) {
                // Validation exceptions are fixed diagnostic labels, never untrusted source.
                feedback=invalid.getMessage();
            }
        }
        reply("No conseguí una tabla rectangular Excel válida. No he creado ningún archivo.");
    }

    private void present(ExcelWorkshop.Draft draft,long initial) {
        if(stamp()!=initial||!motor.isVoiceContextCurrent()) return;
        pending=draft; ownerStamp=initial; expires=SystemClock.elapsedRealtime()+TTL_MS;
        reply("He preparado un borrador de Excel. No he escrito ningún archivo. Revisa todas las celdas y confirma Guardar si quieres crearlo.");
        java.util.function.BiConsumer<ExcelWorkshop.Draft,Long> listener=motor.excelDraftListener;
        if(listener!=null) listener.accept(draft,initial);
    }

    /** Called only by the explicit confirmation button in Salve's chat dialog. */
    void confirm(String id) {
        ExcelWorkshop.Draft draft=pending;
        if(draft==null||!draft.id.equals(id)) return;
        pending=null; // one shot, even on a failed or revoked confirmation
        if(ownerStamp<=0||stamp()!=ownerStamp||SystemClock.elapsedRealtime()>expires) {
            reply("La confirmación ya no está vigente. No he creado el archivo."); return;
        }
        try {
            ExcelWorkshop.Receipt receipt=ExcelWorkshop.write(motor.context.getFilesDir(),draft,()->stamp()==ownerStamp && SystemClock.elapsedRealtime()<=expires);
            // Do not publish a private attachment if the owner left while writing.
            if(stamp()!=ownerStamp) return;
            java.util.function.BiConsumer<ExcelWorkshop.Receipt,Long> listener=motor.excelReceiptListener;
            if(listener!=null) listener.accept(receipt,ownerStamp);
            else reply("El archivo local se escribió y comprobó, pero el chat ya no puede adjuntarlo.");
        } catch(java.io.IOException|RuntimeException failed) {
            reply("No pude comprobar la escritura del archivo Excel. No lo doy por guardado.");
        }
    }

    void list(boolean fromVoice,long dispatchStamp) {
        long initial=stamp();
        if(fromVoice||initial<=0||initial!=dispatchStamp) {
            reply("Abre el chat y verifica tu identidad para consultar tus archivos Excel privados."); return;
        }
        try {
            java.util.List<ExcelWorkshop.Receipt> receipts=ExcelWorkshop.list(motor.context.getFilesDir());
            if(receipts.isEmpty()) { reply("No encontré archivos Excel válidos guardados en el taller."); return; }
            java.util.function.BiConsumer<ExcelWorkshop.Receipt,Long> listener=motor.excelReceiptListener;
            if(listener==null) { reply("Abre el chat para acceder a los archivos Excel."); return; }
            for(ExcelWorkshop.Receipt receipt:receipts) {
                if(stamp()!=initial) return;
                listener.accept(receipt,initial);
            }
        } catch(java.io.IOException|RuntimeException failed) { reply("No pude consultar los archivos Excel locales."); }
    }

    void discard(String id) {
        if(pending!=null&&pending.id.equals(id)) pending=null;
    }
}
