package salve.car;

import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.CarColor;
import androidx.car.app.model.CarIcon;
import androidx.car.app.model.Pane;
import androidx.car.app.model.PaneTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.Template;
import androidx.car.app.versioning.CarAppApiLevels;
import androidx.core.graphics.drawable.IconCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

/**
 * La pantalla de Salve en el coche: su imagen, cómo va la voz («Te escucho…», «Pensando…»,
 * «Hablando…») y un solo botón: «Hablar con Salve» o «Terminar». Siempre dos filas y un botón, para
 * que cada cambio de estado sea un refresco y no un paso nuevo (Android Auto limita los pasos).
 */
final class SalveCarScreen extends Screen {

    private final Handler main = new Handler(Looper.getMainLooper());
    private final CarVoiceStatus.Listener statusListener = () -> main.post(this::refresh);
    private String notice;

    SalveCarScreen(@NonNull CarContext carContext) {
        super(carContext);
        getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onStart(@NonNull LifecycleOwner owner) {
                CarVoiceStatus.addListener(statusListener);
                refresh();
            }
            @Override public void onStop(@NonNull LifecycleOwner owner) {
                CarVoiceStatus.removeListener(statusListener);
                main.removeCallbacksAndMessages(null);
            }
        });
    }

    private void refresh() {
        if (CarVoiceStatus.active()) notice = null;
        invalidate();
    }

    @NonNull @Override public Template onGetTemplate() {
        String id = CarVoiceStatus.sessionId();
        boolean active = id != null;
        Pane.Builder pane = new Pane.Builder()
                .addRow(new Row.Builder().setTitle(CarVoiceStatus.line()).addText(CarVoiceStatus.hint()).build())
                .addRow(new Row.Builder().setTitle(notice != null ? notice
                        : active ? "Sesión iniciada en el móvil." : "Inicia en el móvil mientras estás estacionado.").build())
                .addAction(new Action.Builder()
                        .setTitle(active ? "Terminar" : "Cómo iniciar")
                        .setBackgroundColor(active ? CarColor.RED : CarColor.BLUE)
                        .setOnClickListener(() -> { if (active) end(id); else talk(); })
                        .build());
        if (getCarContext().getCarAppApiLevel() >= CarAppApiLevels.LEVEL_4) {
            pane.setImage(new CarIcon.Builder(
                    IconCompat.createWithResource(getCarContext(), com.salve.app.R.drawable.salve_car)).build());
        }
        return new PaneTemplate.Builder(pane.build())
                .setTitle("Salve")
                .setHeaderAction(Action.APP_ICON)
                .build();
    }

    private void talk() {
        notice = "Estacionado, abre Salve y toca Hablar en el móvil.";
        invalidate();
    }
    private void end(String id) {
        CarVoiceControl.end(id);
        notice = null;
        invalidate();
    }
}
