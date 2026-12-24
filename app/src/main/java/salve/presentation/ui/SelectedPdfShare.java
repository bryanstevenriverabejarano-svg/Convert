package salve.presentation.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.File;
import java.util.concurrent.*;
import salve.core.identity.IdentityManager;
import salve.data.sync.CloudSyncManager;

/** Visible selection and fresh owner review before granting one read-only, non-persistable Android URI. */
final class SelectedPdfShare {
    private static final ExecutorService STAGER = new ThreadPoolExecutor(1,1,30,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(2),r -> {Thread t=new Thread(r,"salve-pdf-share"); t.setDaemon(true); return t;});
    private SelectedPdfShare() {}

    static void share(Activity host,File selected,String chooserTitle,String subject) {
        OwnerSettingsGate.confirm(host,"Compartir PDF seleccionado",
                "Se preparará únicamente este PDF. Elige el destinatario en Android; la app receptora puede guardar su propia copia.",
                () -> selected!=null, () -> stage(host,selected,chooserTitle,subject));
    }
    private static void stage(Activity host,File selected,String title,String subject) {
        final long generation=OwnerSettingsGate.generation(host);
        final android.content.Context app=host.getApplicationContext();
        java.util.function.BooleanSupplier active=()->CloudSyncManager.verifiedOwner(app)
                && IdentityManager.get(app).session().generation()==generation;
        try {
            STAGER.execute(()->{
                File copy=null;
                try {
                    copy=SelectedPdfFilePolicy.stage(selected,app.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS),
                            new File(app.getFilesDir(),"salve-improvement-reports"),app.getCacheDir(),active);
                    final File staged=copy;
                    host.runOnUiThread(()->{
                        if(!OwnerSettingsGate.sameOwner(host,generation)) { staged.delete(); return; }
                        try {
                            Uri uri=FileProvider.getUriForFile(host,host.getPackageName()+".provider",staged);
                            Intent send=new Intent(Intent.ACTION_SEND).setType("application/pdf")
                                    .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            send.setClipData(ClipData.newRawUri("PDF seleccionado",uri));
                            if(subject!=null) send.putExtra(Intent.EXTRA_SUBJECT,subject);
                            host.startActivity(Intent.createChooser(send,title));
                            // Android's task-lifetime read grant is temporary. Do not revoke before the chosen receiver opens it.
                        } catch(RuntimeException failure) { staged.delete(); notice(host); }
                    });
                } catch(Exception failure) {
                    if(copy!=null) copy.delete();
                    host.runOnUiThread(()->{if(OwnerSettingsGate.sameOwner(host,generation)) notice(host);});
                }
            });
        } catch(RejectedExecutionException full) { notice(host); }
    }
    private static void notice(Activity host) {
        if(OwnerSettingsGate.visible(host)) Toast.makeText(host,"No se pudo compartir el PDF seleccionado",Toast.LENGTH_LONG).show();
    }
}
