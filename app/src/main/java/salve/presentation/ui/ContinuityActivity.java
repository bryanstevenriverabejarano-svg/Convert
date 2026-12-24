package salve.presentation.ui;

import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import salve.data.continuity.SalveContinuity;

/** Shows the containment state and offers explicit cleanup of the legacy local credential only. */
public final class ContinuityActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        SalveContinuity continuity = new SalveContinuity(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(padding, padding, padding, padding);
        TextView state = new TextView(this);
        state.setText(continuity.describe());
        root.addView(state);
        Button revoke = new Button(this);
        revoke.setText("Retirar credencial antigua");
        revoke.setOnClickListener(v -> {
            revoke.setEnabled(false);
            new Thread(() -> {
                boolean complete = continuity.disableAuto();
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    state.setText((complete ? "Retirada local confirmada. " :
                            "No he podido confirmar la retirada local; no se ha enviado nada. ") + continuity.describe());
                    revoke.setEnabled(true);
                });
            }, "continuity-revoke").start();
        });
        root.addView(revoke);
        Button close = new Button(this);
        close.setText("Cerrar");
        close.setOnClickListener(v -> finish());
        root.addView(close);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }
}
