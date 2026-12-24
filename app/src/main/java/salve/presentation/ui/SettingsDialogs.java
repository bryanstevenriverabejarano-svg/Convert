package salve.presentation.ui;

import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import salve.core.GeminiService;

/**
 * Ajustes de conexiones externas: buscadores web, clave de Brave, token de GitHub y Gemini.
 * Sacado de MainActivity para aligerarlo; usa la clase original a través de {@code a}.
 */
final class SettingsDialogs {
    private final MainActivity a;

    SettingsDialogs(MainActivity a) { this.a = a; }

    void mostrarBuscadoresWeb() {
        OwnerSettingsGate.ensure(a, "Abrir ajustes de búsqueda", this::showSearchSettings);
    }
    private void showSearchSettings() {
        salve.core.web.SearchEngine current = salve.core.web.WebSearchSettings.load(a, "");
        new AlertDialog.Builder(a).setTitle("Buscadores web")
                .setMessage("Buscador: " + current.id
                        + "\nBrave Search API: " + (salve.core.web.WebSearchKeyStore.hasBraveKey(a) ? "clave guardada" : "sin clave")
                        + "\n\n" + salve.core.web.WebSearchSettings.diagnostic(a)
                        + "\n\nPuedes decir ‘Busca en Google…’, ‘Busca en Brave…’, ‘Busca en Bing…’ o ‘Busca en DuckDuckGo…’. "
                        + "Salve lee resultados públicos. Las páginas que exigen JavaScript, consentimiento o CAPTCHA pueden necesitar el navegador. "
                        + "Con una clave de Brave Search API, el modo Automático usa primero la API oficial, sin CAPTCHA.")
                .setPositiveButton("Elegir buscador", (d, w) -> new AlertDialog.Builder(a).setTitle("Elegir buscador")
                        .setItems(salve.core.web.SearchEngine.LABELS, (dialog, index) -> {
                            String id = salve.core.web.SearchEngine.IDS[index];
                            if (id.equals("brave")) editarClaveBrave();
                            else if (!id.equals("custom")) {
                                OwnerSettingsGate.confirm(a, "Cambiar buscador", "Las consultas futuras se enviarán al buscador elegido: " + id,
                                        () -> true, () -> { salve.core.web.WebSearchSettings.save(a, id, ""); mostrarBuscadoresWeb(); });
                            } else {
                                android.widget.EditText input = new android.widget.EditText(a);
                                input.setSingleLine(true); input.setSaveEnabled(false);
                                input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
                                input.setHint("https://buscador.com/search?q={query}");
                                if (current.id.equals("custom")) input.setText(current.template);
                                AlertDialog editor = new AlertDialog.Builder(a).setTitle("Otro buscador").setView(input)
                                        .setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).create();
                                editor.setOnShowListener(v -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
                                    try {
                                        String reviewed = input.getText().toString().trim();
                                        OwnerSettingsGate.confirm(a, "Cambiar buscador personalizado",
                                                "Revisa el destino de las consultas futuras:\n" + reviewed,
                                                () -> editor.isShowing() && reviewed.equals(input.getText().toString().trim()),
                                                () -> { try { salve.core.web.WebSearchSettings.save(a, "custom", reviewed); editor.dismiss(); mostrarBuscadoresWeb(); }
                                                    catch (IllegalArgumentException invalid) { input.setError("Destino de búsqueda inválido."); } });
                                    } catch (IllegalArgumentException invalid) { input.setError(invalid.getMessage()); }
                                })); OwnerSettingsGate.protect(editor); editor.show();
                            }
                        }).setNegativeButton("Cerrar", null).show())
                .setNeutralButton("Abrir buscador sin recuperar consulta", (d, w) -> {
                    if (!OwnerSettingsGate.owner(a)) return;
                    String url = salve.core.web.WebSearchSettings.lastUrl(a);
                    if (!salve.core.NetworkResourcePolicy.validateKnowledgeUrl(url).allowed) return;
                    new AlertDialog.Builder(a).setTitle("Ver la búsqueda")
                            .setItems(new String[]{"Mini ventana de Salve", "Navegador del móvil"}, (choice, index) -> {
                                try {
                                    if (index == 0) a.startActivity(new Intent(a, DeviceControlActivity.class)
                                            .putExtra(DeviceControlActivity.EXTRA_PANEL, true)
                                            .putExtra(salve.services.MobileWorkspaceService.QUERY, url));
                                    else a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                                } catch (RuntimeException missing) { Toast.makeText(a, "No pude abrir la búsqueda", Toast.LENGTH_LONG).show(); }
                            }).setNegativeButton("Cancelar", null).show();
                }).setNegativeButton("Cerrar", null).show();
    }
    /**
     * Token para que Salve abra issues con sus propuestas de código. Se pide solo el permiso de issues:
     * las pruebas, el PR y la fusión automática los hace GitHub Actions.
     */
    void editarTokenGitHub() {
        OwnerSettingsGate.ensure(a, "Abrir ajustes de GitHub", this::showGitHubSettings);
    }
    private void showGitHubSettings() {
        boolean saved = salve.core.selfpr.SelfPrTokenStore.has(a);
        android.widget.LinearLayout form = new android.widget.LinearLayout(a);
        form.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (20 * a.getResources().getDisplayMetrics().density); form.setPadding(pad, pad / 2, pad, 0);
        android.widget.TextView help = new android.widget.TextView(a);
        help.setText("Con esto Salve puede proponer cambios en su propio código. Dile «abre un PR».\n\n"
                + "1. En GitHub: Settings → Developer settings → Fine-grained tokens → Generate new token.\n"
                + "2. Repository access: Only select repositories → Convert.\n"
                + "3. Permissions: Issues → Read and write. NINGÚN otro permiso.\n"
                + "4. Pega aquí el token (github_pat_…).\n\n"
                + "Salve propone un parche por petición explícita del propietario. GitHub Actions lo prueba y abre un PR borrador. "
                + "No se fusiona automáticamente: revisa y decide tú. "
                + "El token se guarda cifrado y no se envía al modelo."
                + (saved ? "\n\nYa hay un token guardado. Pega otro para sustituirlo." : ""));
        android.widget.EditText input = new android.widget.EditText(a);
        input.setSingleLine(true); input.setHint("github_pat_…");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setSaveEnabled(false);
        form.addView(help); form.addView(input);
        AlertDialog editor = new AlertDialog.Builder(a).setTitle("PRs de Salve (GitHub)").setView(form)
                .setPositiveButton("Guardar", null).setNegativeButton("Cerrar", null).create();
        editor.setOnShowListener(v -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            try {
                String reviewed = input.getText().toString();
                OwnerSettingsGate.confirm(a, "Cambiar credencial de GitHub", "Guardar la clave privada solo para las propuestas de código solicitadas y revisadas por ti. No autoriza cambios automáticos.",
                        () -> editor.isShowing() && reviewed.equals(input.getText().toString()),
                        () -> { try {
                            salve.core.selfpr.SelfPrTokenStore.save(a, reviewed);
                            input.setText("");
                            Toast.makeText(a, "Token guardado.", Toast.LENGTH_SHORT).show(); editor.dismiss();
                        } catch (RuntimeException invalid) { input.setError("No se pudo guardar la credencial."); } });
            } catch (RuntimeException invalid) { input.setError("No se pudo guardar la configuración."); }
        }));
        OwnerSettingsGate.protect(editor);
        editor.setOnDismissListener(d -> input.setText(""));
        editor.show();
        if (saved) {
            android.widget.Button remove = new android.widget.Button(a);
            remove.setText("Quitar token guardado"); remove.setAllCaps(false);
            remove.setOnClickListener(v -> OwnerSettingsGate.confirm(a, "Retirar credencial de GitHub",
                    "Se retira el token guardado localmente; no se modifican repositorios.",
                    editor::isShowing, () -> { salve.core.selfpr.SelfPrTokenStore.remove(a); editor.dismiss(); }));
            form.addView(remove);
        }
    }
    /** La clave de Brave Search API es del dueño: se pega aquí, se cifra y nunca se muestra entera. */
    void editarClaveBrave() {
        OwnerSettingsGate.ensure(a, "Abrir credencial de Brave", this::showBraveSettings);
    }
    private void showBraveSettings() {
        boolean saved = salve.core.web.WebSearchKeyStore.hasBraveKey(a);
        android.widget.LinearLayout form = new android.widget.LinearLayout(a);
        form.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (20 * a.getResources().getDisplayMetrics().density); form.setPadding(pad, pad / 2, pad, 0);
        android.widget.TextView help = new android.widget.TextView(a);
        help.setText("Búsqueda oficial, sin CAPTCHA. Crea una clave en brave.com/search/api (plan de pago por uso con "
                + "crédito mensual gratuito; pon un límite de gasto en su panel). Salve solo envía la consulta, nunca tus recuerdos."
                + (saved ? "\n\nYa hay una clave guardada. Pega otra para sustituirla." : ""));
        android.widget.EditText input = new android.widget.EditText(a);
        input.setSingleLine(true); input.setHint("Clave de la API");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setSaveEnabled(false);
        form.addView(help); form.addView(input);
        AlertDialog.Builder builder = new AlertDialog.Builder(a).setTitle("Brave Search API").setView(form)
                .setPositiveButton("Guardar y usar", null).setNegativeButton("Cancelar", null);
        if (saved) builder.setNeutralButton("Usar la guardada", (d, w) -> {
            OwnerSettingsGate.confirm(a, "Usar buscador Brave", "Las consultas futuras se enviarán a la API de Brave con la clave ya guardada.",
                    () -> true, () -> { salve.core.web.WebSearchSettings.save(a, "brave", ""); mostrarBuscadoresWeb(); });
        });
        AlertDialog editor = builder.create();
        editor.setOnShowListener(v -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            try {
                String reviewed = input.getText().toString();
                OwnerSettingsGate.confirm(a, "Cambiar clave de Brave", "Guardar esta clave para las búsquedas futuras de Brave. Puede consumir cuota.",
                        () -> editor.isShowing() && reviewed.equals(input.getText().toString()),
                        () -> { try {
                            salve.core.web.WebSearchKeyStore.saveBraveKey(a, reviewed); input.setText("");
                            salve.core.web.WebSearchSettings.save(a, "brave", ""); editor.dismiss(); mostrarBuscadoresWeb();
                        } catch (RuntimeException invalid) { input.setError("No se pudo guardar la clave."); } });
            } catch (RuntimeException invalid) { input.setError("No se pudo guardar la configuración."); }
        }));
        OwnerSettingsGate.protect(editor);
        editor.setOnDismissListener(d -> input.setText(""));
        editor.show();
        if (saved) {
            android.widget.Button remove = new android.widget.Button(a);
            remove.setText("Quitar clave guardada"); remove.setAllCaps(false);
            remove.setOnClickListener(v -> OwnerSettingsGate.confirm(a, "Retirar clave de Brave",
                    "Se retira la clave local. Si Brave estaba seleccionado, volverá al modo automático.",
                    editor::isShowing, () -> {
                        salve.core.web.WebSearchKeyStore.removeBraveKey(a);
                        if (salve.core.web.WebSearchSettings.load(a, "").id.equals("brave"))
                            salve.core.web.WebSearchSettings.save(a, "auto", "");
                        editor.dismiss(); mostrarBuscadoresWeb();
                    }));
            form.addView(remove);
        }
    }

    void configurarGemini() {
        OwnerSettingsGate.ensure(a, "Abrir ajustes privados de Gemini", this::showGeminiSettings);
    }
    private void showGeminiSettings() {
        GeminiService service = GeminiService.getInstance(a);
        android.widget.LinearLayout form = new android.widget.LinearLayout(a);
        form.setOrientation(android.widget.LinearLayout.VERTICAL);
        int padding = Math.round(20 * a.getResources().getDisplayMetrics().density);
        form.setPadding(padding, 0, padding, 0);
        TextView info = new TextView(a);
        info.setText("Gemini procesa en Google el texto y las fotos que envíes. Su uso puede consumir cuota de tu cuenta.");
        EditText key = new EditText(a);
        key.setHint("Clave API de Google AI Studio");
        key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        key.setSaveEnabled(false);
        if (service.isAvailable()) key.setHint("Clave guardada; vacía para conservarla");
        EditText model = new EditText(a);
        model.setHint("Identificador del modelo");
        model.setSingleLine(true);
        model.setText(service.getModelName());
        form.addView(info); form.addView(key); form.addView(model);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Configurar Gemini")
                .setView(form).setPositiveButton("Guardar", null)
                .setNeutralButton("Desactivar", (d, which) -> OwnerSettingsGate.confirm(a, "Retirar clave de Gemini",
                        "Se retirará la credencial local del proveedor.", () -> true, () -> service.setApiKey("")))
                .setNegativeButton("Cancelar", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                String reviewedKey = key.getText().toString();
                String reviewedModel = GeminiProtocolName(model.getText().toString());
                OwnerSettingsGate.confirm(a, "Guardar proveedor Gemini",
                        "Google procesará texto y fotos cuando autorices enviarlos. Modelo: " + reviewedModel + ". Puede consumir cuota.",
                        () -> dialog.isShowing() && reviewedKey.equals(key.getText().toString()) &&
                                reviewedModel.equals(GeminiProtocolName(model.getText().toString())),
                        () -> { try {
                            service.configure(reviewedKey.isEmpty() ? service.getApiKey() : reviewedKey, reviewedModel);
                            key.setText(""); dialog.dismiss();
                            Toast.makeText(a, "Configuración guardada; conexión no comprobada.", Toast.LENGTH_SHORT).show();
                        } catch (RuntimeException invalid) { model.setError("No se pudo guardar la configuración."); } });
            } catch (IllegalArgumentException e) { model.setError(e.getMessage()); }
        }));
        OwnerSettingsGate.protect(dialog);
        dialog.setOnDismissListener(d -> key.setText(""));
        dialog.show();
    }
    private static String GeminiProtocolName(String value) { return salve.core.GeminiProtocol.modelName(value); }
}
