package salve.presentation.ui;

import android.app.Activity;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Lifecycle;
import java.util.function.BooleanSupplier;
import salve.core.identity.IdentityManager;
import salve.core.identity.OwnerReviewTicket;
import salve.core.identity.SessionIdentity;

/** Never treat an unlocked phone, ambient speech, a model reply, or a button on an old form as authority. */
final class OwnerSettingsGate {
    private OwnerSettingsGate() {}
    static boolean visible(Activity host) {
        return host instanceof FragmentActivity && !host.isFinishing() && !host.isDestroyed()
                && ((FragmentActivity) host).getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED);
    }
    static boolean owner(Activity host) {
        IdentityManager identity = IdentityManager.get(host);
        return visible(host) && identity.session().state() == SessionIdentity.State.VERIFIED_CREATOR
                && identity.privateAccess();
    }
    static long generation(Activity host) { return IdentityManager.get(host).session().generation(); }
    static boolean sameOwner(Activity host, long generation) {
        return owner(host) && generation(host) == generation;
    }
    static void protect(android.app.Dialog dialog) {
        if (dialog.getWindow() != null)
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
    }
    private static boolean current(BooleanSupplier guard) {
        try { return guard.getAsBoolean(); } catch (RuntimeException invalid) { return false; }
    }
    private static void notice(Activity host) {
        if (visible(host)) Toast.makeText(host,
                "No se realizó el cambio: hace falta confirmar al propietario en el dispositivo.", Toast.LENGTH_SHORT).show();
    }
    /** Reading a private settings view requires a verified owner. A modification always requests fresh verification. */
    static void ensure(Activity host, String title, Runnable read) {
        if (owner(host)) { read.run(); return; }
        begin(host, title, null, () -> true, read);
    }
    static void confirm(Activity host, String title, String detail, BooleanSupplier current, Runnable action) {
        begin(host, title, detail, current, action);
    }
    private static void begin(Activity host, String title, String detail, BooleanSupplier current, Runnable action) {
        if (!visible(host) || !current(current)) { notice(host); return; }
        IdentityManager identity = IdentityManager.get(host);
        if (!identity.biometricAvailable()) { notice(host); return; }
        OwnerReviewTicket ticket = new OwnerReviewTicket(IdentityManager.now(), identity.session().generation());
        identity.attach((FragmentActivity) host);
        identity.requestVerification(title, ok -> {
            if (!current(current) || !ticket.authenticate(ok, owner(host),
                    identity.session().generation(), IdentityManager.now())) {
                ticket.cancel(); notice(host); return;
            }
            if (detail == null) {
                if (ticket.consume(true, owner(host), identity.session().generation(), IdentityManager.now())) action.run();
                return;
            }
            try {
                AlertDialog review = new AlertDialog.Builder(host).setTitle(title).setMessage(detail)
                        .setNegativeButton("Cancelar", (d,w) -> ticket.cancel())
                        .setPositiveButton("Confirmar", (d,w) -> {
                            if (!current(current) || !ticket.consume(true, owner(host),
                                    identity.session().generation(), IdentityManager.now())) {
                                ticket.cancel(); notice(host); return;
                            }
                            action.run();
                        }).create();
                review.setOnDismissListener(d -> ticket.cancel());
                protect(review);
                review.show();
            } catch (RuntimeException unavailable) { ticket.cancel(); notice(host); }
        });
    }
}
