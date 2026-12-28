package salve.core;

import android.os.SystemClock;
import java.io.File;
import salve.avatar.AvatarMotionProtocol;
import salve.core.identity.IdentityManager;
import salve.core.reports.AutonomousReportWriter;
import salve.core.reports.IsolatedReportDraft;
import salve.core.reports.IsolatedReportFlow;
import salve.core.reports.IsolatedReportReceipt;

/** Dedicated typed literal-source PDF route: no model, memory, history or tool execution. */
final class IsolatedReportDesk {
    private final MotorConversacional motor;
    private final IsolatedReportFlow<IsolatedReportReceipt> flow;
    IsolatedReportDesk(MotorConversacional motor) {
        this.motor=motor;
        flow=new IsolatedReportFlow<>(this::stamp,SystemClock::elapsedRealtime);
    }
    private long stamp() {
        IdentityManager identity=IdentityManager.get(motor.context);
        return !motor.closed&&motor.conversationForeground&&motor.creatorSide()&&identity.privateAccess()
                ?identity.session().memoryVerificationStamp(System.currentTimeMillis()):0L;
    }
    private void reply(String text) {
        // This is a fixed status, never the source block; no ordinary history/learning.
        motor.deliverResponse(text,AvatarMotionProtocol.parse(""),false,true,true);
    }
    void propose(String input,boolean voice,long dispatchProof,boolean fictional) {
        flow.clear();
        if(voice) {
            reply("Pide el informe PDF de datos aportados por escrito para revisar y confirmar el archivo.");
            return;
        }
        if(dispatchProof<=0||stamp()!=dispatchProof||fictional) {
            reply("Necesito una sesión del propietario verificada y un turno no ficticio. No he creado ningún archivo.");
            return;
        }
        if(motor.isolatedPdfDraftListener==null||motor.isolatedPdfReceiptListener==null) {
            reply("Abre el chat de Salve para revisar y guardar el informe PDF. No he creado ningún archivo.");
            return;
        }
        if(IsolatedReportDraft.listRequested(input)) {list(dispatchProof);return;}
        IsolatedReportDraft.Request request;
        try{request=IsolatedReportDraft.parse(input);}
        catch(IllegalArgumentException bad){reply(bad.getMessage()+" No he creado ningún archivo.");return;}
        IsolatedReportDraft.Draft draft=flow.prepare(request,dispatchProof);
        if(draft==null||stamp()!=dispatchProof){reply("La verificación cambió. No he creado ningún archivo.");return;}
        reply("He preparado un borrador con los datos aportados. No he escrito ningún archivo. Revisa el texto y confirma Guardar si quieres crearlo.");
        java.util.function.BiConsumer<IsolatedReportDraft.Draft,Long> listener=motor.isolatedPdfDraftListener;
        if(listener!=null&&stamp()==dispatchProof)listener.accept(draft,dispatchProof);
    }
    void confirm(String id) {
        final long proof=flow.ownerStamp();
        final File directory=new File(motor.context.getFilesDir(),IsolatedReportReceipt.DIRECTORY);
        IsolatedReportFlow.Result result=flow.confirm(id,
                (draft,current)->AutonomousReportWriter.saveLiteralConfirmed(motor.context,draft.body,current),
                receipt->{
                    if(stamp()!=proof||!receipt.matches(directory))throw new IllegalStateException("Recibo no vigente");
                    java.util.function.BiConsumer<IsolatedReportReceipt,Long> listener=motor.isolatedPdfReceiptListener;
                    if(listener==null)throw new IllegalStateException("Chat no disponible");
                    listener.accept(receipt,proof);
                });
        if(stamp()!=proof||proof<=0||result==IsolatedReportFlow.Result.NO_DRAFT)return;
        switch(result) {
            case SAVED:
                reply("He guardado y comprobado el PDF local con los datos aportados. Si no aparece adjunto, pide «muestra mis PDF de datos aportados».");
                break;
            case SAVED_NOT_PUBLISHED:
                reply("He guardado el PDF local, pero no pude adjuntarlo al chat. Pide «muestra mis PDF de datos aportados» para recuperarlo.");
                break;
            case WRITE_FAILED:
                reply("No pude comprobar el guardado del PDF. No lo doy por guardado ni adjuntado.");
                break;
            case CANCELLED:
                reply("La confirmación ya no está vigente. No he adjuntado ningún archivo.");
                break;
            default: break;
        }
    }
    private void list(long proof) {
        File directory=new File(motor.context.getFilesDir(),IsolatedReportReceipt.DIRECTORY);
        java.util.List<IsolatedReportReceipt> receipts=IsolatedReportReceipt.list(directory,()->stamp()==proof&&proof>0);
        if(stamp()!=proof)return;
        if(receipts.isEmpty()){reply("No encontré PDF de datos aportados válidos en tu biblioteca privada local.");return;}
        java.util.function.BiConsumer<IsolatedReportReceipt,Long> listener=motor.isolatedPdfReceiptListener;
        if(listener==null){reply("Abre el chat para acceder a los archivos PDF privados.");return;}
        reply("Consulta de PDF privados completada. Abre la tarjeta para previsualizar o descargar.");
        for(IsolatedReportReceipt receipt:receipts) {
            if(stamp()!=proof)return;
            listener.accept(receipt,proof);
        }
    }
    void discard(String id){flow.discard(id);}
}
