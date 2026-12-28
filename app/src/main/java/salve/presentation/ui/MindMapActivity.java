package salve.presentation.ui;

import android.Manifest;
import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import salve.core.identity.IdentityManager;
import salve.core.memory.MemoryExplorerQuery;
import salve.core.memory.MemoryExplorerRepository;
import salve.core.memory.MemoryProvenance;
import salve.core.memory.MemoryPractice;
import salve.core.voice.VoiceCaptureIndicator;
import salve.data.db.MemoriaDatabase;
import salve.data.db.RecuerdoEntity;

/** Offline map and bounded owner-only explorer. Only explicit useful feedback writes derived local metadata. */
public final class MindMapActivity extends Activity {
    private static final int BACKGROUND = 0xFF0B1420, INK = 0xFFDCECFF;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile long ownerStamp;
    private volatile boolean resumed, focused;
    private volatile int generation;
    private LinearLayout root, panel, graphContainer, filterControls;
    private WebView web;
    private boolean webReady, loading, exploring, reviewPending;
    private Button toggle, filterToggle, dateButton, voice, confirm, previous, next, first, last, origin, search, reset;
    private EditText filter;
    private TextView status, card, graphStatus, voiceStatus, reviewStatus;
    private ScrollView scroll;
    private LocalDate date;
    private MemoryExplorerRepository.Page page;
    private SpeechRecognizer recognizer;
    private Button directVoice, useful;
    private MapDirectEarControls directEars;
    private VoiceCaptureIndicator.Lease captureLease;
    private MemoryExplorerQuery.Command pendingCommand;
    private final Runnable accessWatch = new Runnable() {
        @Override public void run() {
            if (!resumed) return;
            if (!authorized()) { deny(); return; }
            long remaining = IdentityManager.get(MindMapActivity.this).session().verifiedAt()
                    + salve.core.identity.SessionIdentity.VERIFICATION_TTL - System.currentTimeMillis();
            main.postDelayed(this, Math.max(1L, Math.min(1000L, remaining)));
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("Mapa de su mente");
        // Start protected; only a verified owner with the visible focused map can take screenshots.
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
    }

    @Override protected void onResume() {
        super.onResume();
        ownerStamp = IdentityManager.get(this).session().memoryVerificationStamp(System.currentTimeMillis());
        resumed = true;
        focused = hasWindowFocus();
        if (!authorized()) { deny(); return; }
        buildView();
        updateScreenshotProtection();
        loadGraph();
        main.post(accessWatch);
    }

    private boolean authorized() {
        IdentityManager identity = IdentityManager.get(getApplicationContext());
        return resumed && ownerStamp > 0 && identity.privateAccess()
                && identity.session().memoryVerificationStamp(System.currentTimeMillis()) == ownerStamp;
    }

    private void updateScreenshotProtection() {
        boolean secure = salve.core.memory.MapPrivateWindowPolicy.shouldSecure(authorized(), resumed,
                hasWindowFocus(), root != null);
        if (secure) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
    }

    private void deny() {
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        clearPrivateView();
        android.widget.Toast.makeText(this, "Verifícate como propietario y vuelve a abrir el mapa.", android.widget.Toast.LENGTH_LONG).show();
        finish();
    }

    @Override protected void onPause() {
        resumed = false;
        focused = false;
        clearPrivateView();
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        this.focused = focused;
        if (!focused) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        else updateScreenshotProtection();
        if (!focused) {
            boolean hadAudio = recognizer != null || (directEars != null && directEars.busy());
            if (directEars != null) directEars.cancel();
            if (recognizer != null) stopVoice();
            pendingCommand = null;
            if (confirm != null) confirm.setVisibility(View.GONE);
            if (hadAudio && voiceStatus != null) voiceStatus.setText("Escucha cancelada al perder el primer plano.");
        } else if (root != null && previous != null) controls();
    }

    @Override protected void onDestroy() {
        resumed = false;
        focused = false;
        clearPrivateView();
        worker.shutdownNow();
        super.onDestroy();
    }

    /** Invalidate pending work and remove visible private content before leaving the screen. */
    private void clearPrivateView() {
        // Restore protection before any background snapshot or stale UI callback.
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        generation++;
        main.removeCallbacks(accessWatch);
        if (directEars != null) { directEars.close(); directEars = null; }
        stopVoice();
        pendingCommand = null;
        page = null; date = null; loading = false; exploring = false; reviewPending = false;
        webReady = false;
        if (web != null) {
            web.stopLoading();
            if (web.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) web.getParent()).removeView(web);
            web.destroy(); web = null;
        }
        if (root != null) root.removeAllViews();
        root = null; panel = null; filterControls = null; filter = null; card = null; status = null;
        voiceStatus = null; graphStatus = null; graphContainer = null; scroll = null; reviewStatus = null; useful = null;
        toggle = null; filterToggle = null; dateButton = null; voice = null; directVoice = null; confirm = null; previous = null;
        next = null; first = null; last = null; origin = null; search = null; reset = null;
    }

    private void buildView() {
        root = column();
        root.setBackgroundColor(BACKGROUND);
        toggle = button("Explorar todos los recuerdos", v -> {
            if (!authorized()) { deny(); return; }
            if (exploring) {
                exploring = false;
                panel.setVisibility(View.GONE);
                filterControls.setVisibility(View.GONE);
                toggle.setText("Explorar todos los recuerdos");
                if (directEars != null) directEars.cancel();
                stopVoice();
                pendingCommand = null; confirm.setVisibility(View.GONE);
                page = null; card.setText(""); status.setText(""); filter.setText(""); date = null; updateDateButton();
                reviewPending = false; reviewStatus.setText("");
                generation++; loading = false; // any in-flight result cannot reopen the panel
                focusGraph(-1);
            } else {
                exploring = true;
                panel.setVisibility(View.VISIBLE);
                toggle.setText("Solo mapa");
                request(MemoryExplorerRepository.Move.SEARCH);
            }
        });
        root.addView(toggle);
        graphContainer = column();
        TextView waiting = label("Leyendo mi mente…");
        waiting.setGravity(Gravity.CENTER);
        graphContainer.addView(waiting, new LinearLayout.LayoutParams(-1, -1));
        root.addView(graphContainer, new LinearLayout.LayoutParams(-1, 0, 3f));

        panel = column();
        panel.setPadding(8, 4, 8, 8);
        LinearLayout filtersBar = row();
        filterToggle = button("Filtros: todos", v -> {
            if (!authorized()) { deny(); return; }
            pendingCommand = null; confirm.setVisibility(View.GONE);
            boolean open = filterControls.getVisibility() != View.VISIBLE;
            filterControls.setVisibility(open ? View.VISIBLE : View.GONE);
        });
        search = button("Buscar / actualizar", v -> request(MemoryExplorerRepository.Move.SEARCH));
        addEqual(filtersBar, filterToggle); addEqual(filtersBar, search); panel.addView(filtersBar);
        filterControls = column();
        filterControls.addView(label("Búsqueda textual por tema o nombre mencionado"));
        filter = new EditText(this);
        filter.setTextColor(INK); filter.setHintTextColor(0xFF93A8BB);
        filter.setHint("Ej.: Nouclau cobre (opcional)");
        filter.setSingleLine(true); filter.setSaveEnabled(false);
        filter.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(160) });
        filter.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        filter.setOnEditorActionListener((v, action, event) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                request(MemoryExplorerRepository.Move.SEARCH); return true;
            }
            return false;
        });
        filterControls.addView(filter);
        LinearLayout dates = row();
        dateButton = button("Todas las fechas", v -> chooseDate());
        reset = button("Quitar filtros", v -> {
            filter.setText(""); date = null; updateDateButton(); request(MemoryExplorerRepository.Move.SEARCH);
        });
        addEqual(dates, dateButton); addEqual(dates, reset); filterControls.addView(dates);
        filterControls.setVisibility(View.GONE);
        panel.addView(filterControls);

        status = label("Catálogo local; pCloud no comprobado.");
        panel.addView(status);
        LinearLayout nav = row();
        first = button("Primero", v -> request(MemoryExplorerRepository.Move.FIRST));
        previous = button("Anterior", v -> request(MemoryExplorerRepository.Move.PREVIOUS));
        next = button("Siguiente", v -> request(MemoryExplorerRepository.Move.NEXT));
        last = button("Último", v -> request(MemoryExplorerRepository.Move.LAST));
        addEqual(nav, first); addEqual(nav, previous); addEqual(nav, next); addEqual(nav, last);
        panel.addView(nav);
        LinearLayout spoken = row();
        directVoice = button("Oídos de Salve", v -> {
            if (!authorized()) { deny(); return; }
            if (recognizer != null || loading || directEars == null) return;
            pendingCommand = null; confirm.setVisibility(View.GONE);
            directEars.click();
        });
        voice = button("Dictado Android", v -> {
            if (directEars != null && directEars.busy()) return;
            if (recognizer != null) {
                try { recognizer.stopListening(); } catch (RuntimeException failed) { stopVoice(); }
            } else startVoice();
        });
        origin = button("Origen del registro", v -> request(MemoryExplorerRepository.Move.CURRENT));
        addEqual(spoken, directVoice); addEqual(spoken, voice); addEqual(spoken, origin); panel.addView(spoken);
        voiceStatus = label("Oídos de Salve: pulsa, espera HABLA AHORA y termina. Dictado Android es una alternativa local explícita.");
        voiceStatus.setTextSize(13); panel.addView(voiceStatus);
        confirm = button("Aplicar orden reconocida", v -> {
            MemoryExplorerQuery.Command command = pendingCommand;
            pendingCommand = null; confirm.setVisibility(View.GONE);
            if (command != null) execute(command);
        });
        confirm.setVisibility(View.GONE); panel.addView(confirm);
        useful = button("Marcar útil (piloto local)", v -> markUseful());
        reviewStatus = label("Solo marcas explícitas, una por recuerdo cada seis horas. Aún no cambia el orden de búsqueda.");
        reviewStatus.setTextSize(13);
        panel.addView(useful); panel.addView(reviewStatus);
        directEars = new MapDirectEarControls(this, ownerStamp,
                () -> authorized() && exploring && root != null && recognizer == null && !loading,
                new MapDirectEarControls.View() {
                    @Override public void status(String button, String message) {
                        if (!authorized() || root == null || !exploring) return;
                        directVoice.setText(button); voiceStatus.setText(message); controls();
                    }
                    @Override public void propose(salve.core.memory.MapEarCommandAdmission.Proposal proposal) {
                        if (!authorized() || root == null || !exploring || !hasWindowFocus() || loading) return;
                        // Gemma supplies no calibrated ASR confidence. A fresh explicit confirmation
                        // is mandatory, even for "siguiente"; the map only accepts bounded commands.
                        voiceStatus.setText("Oídos: " + proposal.backend + "\nEntendí: " + proposal.heard);
                        pendingCommand = proposal.command; confirm.setVisibility(View.VISIBLE); controls();
                    }
                });

        // Only the record scrolls. Navigation and voice remain visible while reading long text.
        scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout detail = column();
        scroll.addView(detail);
        card = label(""); card.setTextIsSelectable(true); detail.addView(card);
        graphStatus = label(""); detail.addView(graphStatus);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(panel, new LinearLayout.LayoutParams(-1, 0, 5f));
        panel.setVisibility(View.GONE);
        setContentView(root);
        controls();
    }

    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); return l; }
    private TextView label(String t) { TextView v = new TextView(this); v.setTextColor(INK); v.setTextSize(15); v.setText(t); return v; }
    private Button button(String t, View.OnClickListener action) {
        Button b = new Button(this); b.setText(t); b.setAllCaps(false); b.setOnClickListener(action); return b;
    }
    private void addEqual(LinearLayout layout, View v) { layout.addView(v, new LinearLayout.LayoutParams(0, -2, 1f)); }

    private void loadGraph() {
        // Separate from the explorer generation: hiding the browser must not discard the map.
        final long stamp = ownerStamp;
        final LinearLayout target = graphContainer;
        worker.execute(() -> {
            if (!authorized() || ownerStamp != stamp) return;
            String html;
            try {
                java.io.File file = salve.core.MindRuntime.get(getApplicationContext()).exportMindMap();
                html = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            } catch (Exception failed) { html = null; }
            final String result = html;
            main.post(() -> {
                if (!authorized() || ownerStamp != stamp || target != graphContainer || root == null) return;
                target.removeAllViews();
                if (result == null) { target.addView(label("No pude leer el gráfico; el catálogo local sigue disponible.")); return; }
                web = new WebView(this);
                final WebView local = web;
                local.setBackgroundColor(Color.rgb(11, 20, 32));
                WebSettings s = local.getSettings();
                s.setJavaScriptEnabled(true);
                s.setAllowFileAccess(false); s.setAllowContentAccess(false);
                s.setBlockNetworkLoads(true); s.setBlockNetworkImage(true);
                local.setWebViewClient(new WebViewClient() {
                    @Override public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest r) { return true; }
                    @Override public void onPageFinished(WebView v, String url) {
                        if (v == web && authorized()) { webReady = true; if (page != null && page.row != null) focusGraph(page.row.id); }
                    }
                });
                target.addView(local, new LinearLayout.LayoutParams(-1, -1));
                local.post(() -> { if (web == local && authorized()) local.loadDataWithBaseURL(null, result, "text/html", "utf-8", null); });
            });
        });
    }

    private void chooseDate() {
        if (!authorized()) { deny(); return; }
        LocalDate initial = date == null ? LocalDate.now() : date;
        DatePickerDialog dialog = new DatePickerDialog(this, (v, y, m, d) -> {
            if (!authorized()) { deny(); return; }
            date = LocalDate.of(y, m + 1, d); updateDateButton(); request(MemoryExplorerRepository.Move.SEARCH);
        }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
        dialog.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Todas", (d, which) -> {
            if (authorized()) { date = null; updateDateButton(); request(MemoryExplorerRepository.Move.SEARCH); }
        });
        dialog.show();
    }

    private void updateDateButton() {
        dateButton.setText(date == null ? "Todas las fechas" : date.toString());
        String current = filter.getText().toString().trim();
        if (date == null && current.isEmpty()) filterToggle.setText("Filtros: todos");
        else filterToggle.setText("Filtros aplicados");
    }

    private void request(MemoryExplorerRepository.Move move) {
        if (!authorized()) { deny(); return; }
        if (!exploring || loading || root == null) return;
        pendingCommand = null; confirm.setVisibility(View.GONE);
        MemoryExplorerQuery query;
        try {
            query = move == MemoryExplorerRepository.Move.SEARCH || page == null
                    ? new MemoryExplorerQuery(filter.getText().toString(), date, ZoneId.systemDefault()) : page.query;
        } catch (RuntimeException invalid) { status.setText(invalid.getMessage()); return; }
        if (move == MemoryExplorerRepository.Move.SEARCH) {
            filterControls.setVisibility(View.GONE);
            filter.clearFocus();
            try {
                android.view.inputmethod.InputMethodManager keyboard =
                        (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.hideSoftInputFromWindow(filter.getWindowToken(), 0);
            } catch (RuntimeException ignored) {}
            updateDateButton();
        }
        final int request = ++generation;
        final MemoryExplorerRepository.Page prior = page;
        reviewPending = false; reviewStatus.setText("");
        loading = true;
        status.setText("Consultando recuerdos del móvil…");
        controls();
        worker.execute(() -> {
            if (!authorized() || generation != request) return;
            MemoryExplorerRepository.Page result;
            try { result = new MemoryExplorerRepository(MemoriaDatabase.getInstance(getApplicationContext())).load(query, prior, move); }
            catch (RuntimeException failed) { result = null; }
            final MemoryExplorerRepository.Page found = result;
            main.post(() -> {
                if (!authorized() || generation != request || root == null || !exploring) return;
                loading = false;
                if (found == null) {
                    status.setText("No pude consultar el catálogo. No significa que falten recuerdos.");
                    controls(); return;
                }
                page = found;
                render();
            });
        });
    }

    private void controls() {
        boolean directBusy = directEars != null && directEars.busy();
        boolean ready = !loading && recognizer == null && !directBusy;
        boolean any = ready && page != null && page.row != null;
        previous.setEnabled(any && page.position > 1); first.setEnabled(any && page.position > 1);
        next.setEnabled(any && page.position < page.total); last.setEnabled(any && page.position < page.total);
        origin.setEnabled(any); search.setEnabled(ready); reset.setEnabled(ready); dateButton.setEnabled(ready);
        voice.setEnabled(!loading && !directBusy); confirm.setEnabled(ready); filterToggle.setEnabled(ready);
        if (directVoice != null) { directVoice.setEnabled(!loading && recognizer == null); if (!directBusy) directVoice.setText("Oídos de Salve"); }
        useful.setEnabled(any && !reviewPending);
    }

    /**
     * Positive feedback on this exact visible record, not navigation or a
     * recognized voice phrase. No automatic reinforcement of suggestions.
     */
    private void markUseful() {
        if (!authorized()) { deny(); return; }
        if (!hasWindowFocus() || !exploring || loading || reviewPending || recognizer != null || (directEars != null && directEars.busy()) || page == null || page.row == null) return;
        final RecuerdoEntity shown = page.row;
        final long stamp = ownerStamp;
        final int current = generation;
        reviewPending = true;
        reviewStatus.setText("Comprobando el registro local…");
        controls();
        worker.execute(() -> {
            MemoryPractice.Result result;
            try {
                result = salve.core.MindRuntime.get(getApplicationContext())
                        .markMemoryUseful(shown, stamp, () -> authorized() && focused && generation == current);
            } catch (RuntimeException unavailable) { result = MemoryPractice.Result.FAILED; }
            final MemoryPractice.Result marked = result;
            main.post(() -> {
                if (!authorized() || generation != current || root == null || !exploring) return;
                reviewPending = false;
                reviewStatus.setText(marked.message());
                controls();
            });
        });
    }

    private void render() {
        if (!authorized()) { deny(); return; }
        controls();
        String selected = (page.query.day == null ? "todas las fechas" : page.query.day.toString())
                + (page.query.text.isEmpty() ? "" : " · texto: " + page.query.text);
        if (page.row == null) {
            status.setText("0 coincidencias locales · " + selected + "\nNo confirma que no existan copias en pCloud.");
            card.setText(""); graphStatus.setText(""); focusGraph(-1); return;
        }
        status.setText(page.position + " de " + page.total + " coincidencias locales · " + selected
                + "\n" + (page.position == page.total ? "No quedan más en este móvil con estos filtros."
                : (page.total - page.position) + " por recorrer.")
                + " Pulsa actualizar si han llegado recuerdos nuevos.");
        RecuerdoEntity r = page.row;
        String dateText = r.timestamp <= 0 ? "Sin fecha" : java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(r.timestamp));
        String text = r.frase == null ? "" : r.frase;
        boolean fragment = text.length() > 4000;
        String shown = fragment ? text.substring(0, 4000) + "\n[Vista parcial del registro]" : text;
        String kind = MemoryProvenance.kind(r);
        String nature = "sintesis_agente".equals(kind) ? "Resumen derivado" :
                "investigacion_publica".equals(kind) ? "Investigación pública" :
                "configuracion_sistema".equals(kind) ? "Configuración del sistema" :
                "declaracion_usuario".equals(kind) ? "Declaración de usuario" : "Registro sin autoría confirmada";
        card.setText("recuerdos:" + r.id + " · fecha del registro: " + dateText + "\n"
                + nature + " · " + (MemoryProvenance.hasTag(r, "pcloud") ? "restaurado de pCloud" : "persistido en el móvil")
                + "\n" + (MemoryProvenance.isVerifiedOwnerDeclaration(r) ? "Autor propietario marcado como verificado."
                : "No confirma autor propietario.") + "\n"
                + "Texto del registro, no una copia verificada de la conversación o medio original."
                + "\n\n" + shown);
        scroll.post(() -> { if (authorized() && scroll != null) scroll.scrollTo(0,0); });
        focusGraph(r.id);
    }

    private void focusGraph(int id) {
        if (graphStatus == null || !authorized()) return;
        if (web == null || !webReady) {
            if (id > 0) graphStatus.setText("Resultado local; el gráfico es una muestra.");
            return;
        }
        final WebView selectedWeb = web;
        web.evaluateJavascript("typeof window.salveFocusMemory==='function' && window.salveFocusMemory(" + id + ")", value -> {
            if (!authorized() || selectedWeb != web || graphStatus == null || root == null) return;
            if (id > 0 && page != null && page.row != null && page.row.id == id) graphStatus.setText(
                    "true".equals(value) ? "Nodo localizado en el gráfico." : "Este recuerdo está fuera de la muestra gráfica; la tarjeta sigue disponible.");
        });
    }

    private boolean voiceAvailable() {
        if (!hasWindowFocus() || !authorized() || !exploring || loading) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            voiceStatus.setText("Reconocimiento local no disponible. Usa los controles; no se enviará audio a Internet."); return false;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            voiceStatus.setText("Concede el permiso de micrófono desde Hablar con Salve y vuelve al mapa."); return false;
        }
        AudioManager audio = (AudioManager)getSystemService(Context.AUDIO_SERVICE);
        if (LiveVoiceSession.isAnyShowing() || salve.services.VoiceForegroundService.isRunning()
                || salve.services.WakeWordService.isEnabled(this) || VoiceCaptureIndicator.current().isActive()
                || audio == null || audio.getMode() != AudioManager.MODE_NORMAL || audio.isMusicActive()
                || !audio.getActiveRecordingConfigurations().isEmpty()) {
            voiceStatus.setText("Hay otra escucha, voz o audio activo. Termínalo antes de usar la voz local del mapa.");
            return false;
        }
        return true;
    }

    private void startVoice() {
        if (!authorized()) { deny(); return; }
        if (directEars != null && directEars.busy()) return;
        try { if (!voiceAvailable()) return; }
        catch (RuntimeException unavailable) { voiceStatus.setText("No pude comprobar el acceso seguro al micrófono."); return; }
        pendingCommand = null; confirm.setVisibility(View.GONE);
        try {
            final SpeechRecognizer capture = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer = capture;
            captureLease = VoiceCaptureIndicator.current().open();
            capture.setRecognitionListener(new RecognitionListener() {
                private boolean valid() { return recognizer == capture && authorized() && exploring && hasWindowFocus(); }
                @Override public void onReadyForSpeech(Bundle p) {
                    if (valid()) { captureLease.ready(); voiceStatus.setText("HABLA AHORA · orden de mapa"); }
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rms) {}
                @Override public void onBufferReceived(byte[] bytes) {}
                @Override public void onEndOfSpeech() {
                    if (valid()) { if (captureLease != null) captureLease.close(); voiceStatus.setText("Reconociendo la orden…"); }
                }
                @Override public void onError(int error) {
                    if (recognizer != capture) return;
                    stopVoice();
                    if (authorized() && root != null) voiceStatus.setText("No pude reconocer una orden. Inténtalo otra vez; el recuerdo no ha cambiado.");
                }
                @Override public void onResults(Bundle results) {
                    boolean accepted = valid();
                    if (recognizer != capture) return;
                    stopVoice();
                    if (!accepted) return;
                    ArrayList<String> words = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (words == null || words.isEmpty()) { voiceStatus.setText("No entendí una orden."); return; }
                    LocalDate today = LocalDate.now();
                    MemoryExplorerQuery.Command command = MemoryExplorerQuery.command(words.get(0), today);
                    if (command == null) { voiceStatus.setText("No reconocí una orden del mapa. No he cambiado nada."); return; }
                    float[] confidence = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
                    boolean clear = confidence != null && confidence.length > 0 && confidence[0] >= .75f;
                    for (int i = 1; i < words.size(); i++) {
                        MemoryExplorerQuery.Command alt = MemoryExplorerQuery.command(words.get(i), today);
                        if (alt == null || alt.action != command.action || !alt.text.equals(command.text)
                                || !java.util.Objects.equals(alt.day, command.day)) { clear = false; break; }
                    }
                    voiceStatus.setText("Entendí: " + words.get(0));
                    if (clear) execute(command);
                    else { pendingCommand = command; confirm.setVisibility(View.VISIBLE); controls(); }
                }
                @Override public void onPartialResults(Bundle p) {}
                @Override public void onEvent(int type, Bundle p) {}
            });
            Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            voice.setText("Terminar escucha"); voiceStatus.setText("Preparando reconocimiento local…");
            controls(); capture.startListening(request);
            main.postDelayed(() -> {
                if (recognizer == capture) {
                    stopVoice();
                    if (authorized() && root != null) voiceStatus.setText("Escucha terminada; no se aplicó una orden.");
                }
            }, 17000);
        } catch (RuntimeException failure) {
            stopVoice(); if (root != null) voiceStatus.setText("No pude iniciar voz local. Usa los controles.");
        }
    }

    private void stopVoice() {
        SpeechRecognizer old = recognizer; recognizer = null;
        if (captureLease != null) { captureLease.close(); captureLease = null; }
        if (old != null) {
            try { old.cancel(); } catch (RuntimeException ignored) {}
            try { old.destroy(); } catch (RuntimeException ignored) {}
        }
        if (voice != null) voice.setText("Dictado Android");
        if (root != null && previous != null) controls();
    }

    private void execute(MemoryExplorerQuery.Command command) {
        if (!authorized()) { deny(); return; }
        if (!exploring || loading) return;
        switch (command.action) {
            case NEXT: request(MemoryExplorerRepository.Move.NEXT); break;
            case PREVIOUS: request(MemoryExplorerRepository.Move.PREVIOUS); break;
            case FIRST: request(MemoryExplorerRepository.Move.FIRST); break;
            case LAST: request(MemoryExplorerRepository.Move.LAST); break;
            case ORIGIN: case COUNT: request(MemoryExplorerRepository.Move.CURRENT); break;
            case ALL: filter.setText(""); date = null; updateDateButton(); request(MemoryExplorerRepository.Move.SEARCH); break;
            case DAY: date = command.day; updateDateButton(); request(MemoryExplorerRepository.Move.SEARCH); break;
            case TEXT: filter.setText(command.text); request(MemoryExplorerRepository.Move.SEARCH); break;
            case DAY_AND_TEXT: date = command.day; filter.setText(command.text); updateDateButton(); request(MemoryExplorerRepository.Move.SEARCH); break;
        }
    }
}
