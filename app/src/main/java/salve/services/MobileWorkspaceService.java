package salve.services;

import android.accessibilityservice.AccessibilityService;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.net.*;
import android.net.http.SslError;
import android.os.*;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.webkit.*;
import android.widget.*;
import java.io.ByteArrayInputStream;
import salve.core.devicecontrol.BrowserRecovery;
import salve.core.devicecontrol.MobileBrowserPolicy;
import salve.core.web.WebSearchSettings;
import salve.presentation.ui.DeviceControlActivity;
import salve.core.text.FastText;

/** Visible, explicitly started workspace. Web pages have no bridge to Android actions or memory. */
public final class MobileWorkspaceService extends Service {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^(No |Sin conexión|El sitio|La carga|Conexión|Android cerró|El certificado).*");

    public static final String QUERY = "mobile_query";
    public static final String MEDIA = "mobile_media";
    public static final String MEDIA_AUTOPLAY = "mobile_media_autoplay";
    /** Abre la ventana en directo sin búsqueda: solo enseña lo que Salve hace. */
    public static final String LIVE = "mobile_live";
    private static final String STOP = "salve.mobile.STOP";
    private static final String CHANNEL = "salve_mobile_workspace";
    private static final int NOTIFICATION = 3103;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BrowserRecovery recovery = new BrowserRecovery();
    private String externalTarget;
    private WindowManager manager;
    private WindowManager.LayoutParams layout;
    private LinearLayout panel, body, browserPage, controlPage;
    private TextView status, observation, trace;
    private final java.util.ArrayDeque<String> readings = new java.util.ArrayDeque<>();
    /** Búsqueda de YouTube cuyo primer vídeo hay que abrir; null si no hay reproducción pendiente. */
    private String mediaQuery;
    private boolean mediaAutoplay;
    private int mediaAttempts;
    private final salve.core.web.SearchLive.Listener live = new salve.core.web.SearchLive.Listener() {
        @Override public void onSearch(String value) {
            if (!liveCurrent() || query == null) return;
            readings.clear(); readingUrls.clear(); showReadings();
            feed("🔎 Busco en " + engineName(value) + ": «" + shortText(value, 80) + "»");
            query.setText(value); search(); report("Salve está buscando: " + value);
        }
        @Override public void onReading(String url, String title) {
            if (!liveCurrent()) return;
            String host = Uri.parse(url).getHost();
            String line = "· " + (host == null ? url : host) + (title.isEmpty() ? "" : " — " + title);
            readings.addLast(line); readingUrls.addLast(url);
            while (readings.size() > 4) { readings.removeFirst(); readingUrls.removeFirst(); }
            showReadings();
            feed("📖 Leo " + (host == null ? url : host) + (title.isEmpty() ? "" : ": " + shortText(title, 60)));
        }
        @Override public void onActivity(String text) { if (liveCurrent()) feed("💭 " + shortText(text, 110)); }
        @Override public void onTyping(String text) {
            if (!liveCurrent()) return;
            // Si ya lo vimos escribirse en directo, no se vuelve a teclear.
            if (drafting) { drafting = false; typed = shortText(text, 220); typedShown = typed.length(); renderFeed(); return; }
            type(text);
        }
        @Override public void onDraft(String text) {
            if (!liveCurrent()) return;
            main.removeCallbacks(typer);
            if (!drafting && !typed.isEmpty()) { feed.addLast("✍ " + shortText(typed, 160)); while (feed.size() > 4) feed.removeFirst(); }
            drafting = true;
            String tail = FastText.collapseSpaces(text).trim();
            typed = tail.length() > 220 ? "…" + tail.substring(tail.length() - 219) : tail; typedShown = typed.length();
            renderFeed();
        }
        @Override public void onImages(String subject, salve.core.web.SearchLive.ImagesCallback callback) { if (liveCurrent()) lookAtImages(subject, callback); else callback.done(null, "ventana pausada o acceso revocado"); }
        @Override public void onMarkImage(int index, String label, boolean chosen) {
            if (!liveCurrent()) return;
            WebView view = web;
            if (view != null) view.evaluateJavascript(salve.core.web.GoogleImages.markJs(index, chosen), null);
            feed((chosen ? "✔ Elijo «" : "👁 Miro «") + shortText(label, 60) + "»");
        }
    };
    /** Quien espera las miniaturas de Google Imágenes (null si no hay una búsqueda de imágenes en curso). */
    private salve.core.web.SearchLive.ImagesCallback pendingImages;
    private int imagesAttempts;
    private final Runnable collectImages = this::collectImages;
    private final Runnable imagesTimeout = () -> finishImages(null, "Google Imágenes no terminó de cargar");
    /** Lo que Salve va haciendo (se enseña lo más reciente arriba). */
    private final java.util.ArrayDeque<String> feed = new java.util.ArrayDeque<>();
    private final java.util.ArrayDeque<String> readingUrls = new java.util.ArrayDeque<>();
    private String typed = "";
    private int typedShown;
    private final Runnable typer = new Runnable() {
        @Override public void run() {
            if (destroyed || typedShown >= typed.length()) return;
            typedShown = Math.min(typed.length(), typedShown + 3);
            renderFeed();
            if (typedShown < typed.length()) main.postDelayed(this, 35);
        }
    };
    /** En directo: ventana pequeña que enseña lo que hace. Ampliada: navegador y controles a mano. */
    private boolean compact = true, browsing, drafting;
    private LinearLayout tabsRow, searchRow, sourcesBox;
    private TextView feedView;
    private Button expand;
    private EditText query, text, label;
    private volatile WebView web;
    private boolean added, collapsed, receiverRegistered, networkRegistered, reviewing;
    private volatile boolean destroyed;
    private long observationOwner = -1, pendingOwner = -1;
    private volatile long controlsOwner = -1;
    private boolean pageFailed;
    private volatile boolean paused;
    private boolean authorizedOwner() {
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(this);
        return !destroyed && !locked() && identity.privateAccess()
                && controlsOwner>=0 && controlsOwner==identity.session().generation();
    }
    private boolean browserRequestAllowed(WebView view) {
        return view!=null && view==web && !paused && authorizedOwner();
    }
    private boolean liveCurrent() { return !paused && authorizedOwner() && currentControlOwner(); }
    private long controlRevision, pageRevision;
    private ConnectivityManager connectivity;
    private String pendingText = "";
    private long nextRetry;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { visibility(); }
    };
    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network value) { main.post(MobileWorkspaceService.this::tick); }
        @Override public void onLost(Network value) { main.post(MobileWorkspaceService.this::tick); }
        @Override public void onCapabilitiesChanged(Network value, NetworkCapabilities caps) { main.post(MobileWorkspaceService.this::tick); }
    };
    private final Runnable clock = new Runnable() {
        @Override public void run() { if (!destroyed) { tick(); main.postDelayed(this, 1000); } }
    };
    /** Abre YouTube en la mini ventana; con autoplay pone el primer resultado. */
    public static boolean openMedia(Context context, String query, boolean autoplay) {
        if (!Settings.canDrawOverlays(context)) return false;
        try {
            context.startForegroundService(new Intent(context, MobileWorkspaceService.class)
                    .putExtra(MEDIA, query).putExtra(MEDIA_AUTOPLAY, autoplay));
            return true;
        } catch (RuntimeException unavailable) { return false; }
    }
    public static void close(Context context) {
        try { context.startService(new Intent(context, MobileWorkspaceService.class).setAction(STOP)); }
        catch (RuntimeException notRunning) { /* No estaba abierta. */ }
    }
    public static boolean openLive(Context context) {
        try {
            if (!Settings.canDrawOverlays(context)) return false;
            context.startForegroundService(new Intent(context, MobileWorkspaceService.class).putExtra(LIVE, true));
            return true;
        } catch (RuntimeException unavailable) { return false; }
    }
    public static boolean open(Context context, String query) {
        if (!Settings.canDrawOverlays(context)) return false;
        try {
            context.startForegroundService(new Intent(context, MobileWorkspaceService.class).putExtra(QUERY, query));
            return true;
        } catch (RuntimeException unavailable) { return false; }
    }
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        try {
            if (panel == null) { notification(); createPanel(); observeEnvironment(); salve.core.web.SearchLive.register(live); }
            if(!authorizedOwner()) return START_NOT_STICKY;
            String media = intent == null ? null : intent.getStringExtra(MEDIA);
            String search = intent == null ? null : intent.getStringExtra(QUERY);
            if (media != null && !media.trim().isEmpty()) playMedia(media, intent.getBooleanExtra(MEDIA_AUTOPLAY, false));
            else if (search != null && !search.trim().isEmpty()) {
                mediaQuery = null; feed("🔎 Busco en " + engineName(search) + ": «" + shortText(search, 80) + "»");
                query.setText(search); search();
            }
            else if (intent != null && intent.getBooleanExtra(LIVE, false)) { if (feed.isEmpty()) feed("👁 Aquí verás lo que pienso, busco, leo y escribo."); collapse(false); }
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, "No pude abrir la ventana. Revisa el permiso y Android System WebView.", Toast.LENGTH_LONG).show();
            stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void notification() {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "Panel móvil de Salve", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, DeviceControlActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, MobileWorkspaceService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_menu_search)
                .setContentTitle("Salve · panel flotante activo").setContentText("Búsquedas y controles visibles. Cierra el panel para detenerlo.")
                .setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null, "Cerrar", stop).build()).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(NOTIFICATION, notification);
    }
    private void createPanel() {
        manager = getSystemService(WindowManager.class);
        panel = column(); panel.setPadding(dp(8), dp(6), dp(8), dp(6)); panel.setBackgroundColor(Color.rgb(19, 36, 49));
        LinearLayout header = row(panel);
        TextView title = message(header, "● Salve en directo"); title.setTextSize(14);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, dp(40), 3)); title.setGravity(Gravity.CENTER_VERTICAL);
        expand = button(header, "⤢", () -> { compact = !compact; applyMode(); }); expand.setContentDescription("Ampliar a navegador y controles, o volver a la vista en directo");
        Button minimize = button(header, "−", () -> collapse(!collapsed)); minimize.setContentDescription("Minimizar o ampliar panel");
        Button close = button(header, "×", this::stopSelf); close.setContentDescription("Cerrar panel y detener búsqueda");
        installDrag(title);
        body = column(); panel.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        Button journal = button(row(body), "Registro de ejecución", () -> {
            collapse(true);
            startActivity(new Intent(this, salve.presentation.ui.ExecutionJournalActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        });
        journal.setContentDescription("Abrir las notas completas de cada tarea");
        feedView = message(body, ""); feedView.setTextSize(13); feedView.setMaxLines(7);
        feedView.setLineSpacing(0, 1.1f); feedView.setPadding(dp(2), dp(2), dp(2), dp(4));
        status = message(body, "Elige Web o Móvil. Puedes minimizar esta ventana mientras usas otras apps.");
        status.setMaxLines(4); status.setTextSize(13);
        LinearLayout tabs = row(body); tabsRow = tabs;
        button(tabs, "Web", () -> tab(true)); button(tabs, "Móvil", () -> tab(false)); button(tabs, "Pausar", this::pause);
        browserPage = column(); body.addView(browserPage, new LinearLayout.LayoutParams(-1, 0, 1));
        query = input(browserPage, "Busca o pega una dirección HTTPS", 1000);
        LinearLayout searchButtons = row(browserPage); searchRow = searchButtons;
        button(searchButtons, "Buscar", this::search);
        button(searchButtons, "Atrás web", () -> { if (!authorizedOwner()) return; recovery.pause(); if (web != null && web.canGoBack()) { recovery.userInteraction(); webAttempt = recovery.generation(); paused = false; web.goBack(); } });
        button(searchButtons, "Navegador", this::externalBrowser);
        trace = message(browserPage, ""); trace.setTextSize(12); trace.setMaxLines(4); trace.setVisibility(View.GONE);
        // Páginas que ha leído: tocar una la abre aquí para revisarla juntos.
        sourcesBox = column(); browserPage.addView(sourcesBox, new LinearLayout.LayoutParams(-1, -2));
        createWebView();
        controlPage = column(); body.addView(controlPage, new LinearLayout.LayoutParams(-1, 0, 1)); controlPage.setVisibility(View.GONE);
        ScrollView scroll = new ScrollView(this); controlPage.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout controls = column(); scroll.addView(controls);
        message(controls, "Prepara el texto; selecciona después el campo en la otra app y pulsa Revisar escritura. Cada acción se revisa sobre su destino.");
        text = input(controls, "Texto para escribir (reemplaza el campo)", 4000); text.setMaxLines(3);
        controlsOwner = salve.core.identity.IdentityManager.get(this).session().generation();
        button(controls, "Preparar texto", () -> {
            if (!currentControlOwner()) { report("Verifica al propietario y prepara el texto de nuevo."); return; }
            pendingOwner = controlsOwner;
            pendingText = text.getText().toString(); releaseFocus();
            report(pendingText.isEmpty() ? "Escribe primero el texto." : "Texto preparado. Toca el campo en la otra app y vuelve a Revisar escritura.");
        });
        button(controls, "Revisar escritura", () -> actOnApp(true));
        label = input(controls, "Etiqueta exacta del botón, por ejemplo Enviar", 160);
        button(controls, "Revisar toque", () -> actOnApp(false));
        LinearLayout navigation = row(controls);
        button(navigation, "Atrás", () -> global(AccessibilityService.GLOBAL_ACTION_BACK));
        button(navigation, "Inicio", () -> global(AccessibilityService.GLOBAL_ACTION_HOME));
        button(navigation, "Recientes", () -> global(AccessibilityService.GLOBAL_ACTION_RECENTS));
        button(controls, "Leer pantalla actual", this::readScreen);
        button(controls, "Apps y borrador de WhatsApp", this::openDevices);
        observation = message(controls, "La lectura de pantalla aparecerá aquí solo cuando la solicites."); observation.setTextIsSelectable(true);
        layout = new WindowManager.LayoutParams(dp(350), dp(530), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, PixelFormat.TRANSLUCENT);
        layout.gravity = Gravity.TOP | Gravity.LEFT; layout.x = dp(10); layout.y = dp(80);
        layout.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        panel.setOnTouchListener((v, event) -> { if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) releaseFocus(); return false; });
        applyMode(); attach(); visibility();
    }
    /** En directo: solo lo que hace y, si busca, la página de resultados en pequeño. */
    private void applyMode() {
        if (panel == null) return;
        int tools = compact ? View.GONE : View.VISIBLE;
        tabsRow.setVisibility(tools); status.setVisibility(tools); query.setVisibility(tools); searchRow.setVisibility(tools);
        feedView.setVisibility(compact ? View.VISIBLE : View.GONE);
        if (compact) { browserPage.setVisibility(View.VISIBLE); controlPage.setVisibility(View.GONE); }
        if (web != null) web.setVisibility(compact && !browsing ? View.GONE : View.VISIBLE);
        if (expand != null) expand.setText(compact ? "⤢" : "⤡");
        showReadings(); renderFeed();
        if (layout != null) { bounds(); update(); }
    }
    private void feed(String line) {
        main.removeCallbacks(typer);
        if (!typed.isEmpty()) { feed.addLast("✍ " + shortText(typed, 160)); typed = ""; typedShown = 0; }
        if (!feed.isEmpty() && feed.peekLast().equals(line)) return;
        feed.addLast(line);
        while (feed.size() > 5) feed.removeFirst();
        renderFeed();
    }
    private void type(String text) {
        main.removeCallbacks(typer);
        if (!typed.isEmpty()) feed.addLast("✍ " + shortText(typed, 160));
        while (feed.size() > 4) feed.removeFirst();
        typed = shortText(text, 220); typedShown = 0;
        main.post(typer);
    }
    private void renderFeed() {
        if (feedView == null) return;
        // Lo más reciente arriba: si las líneas largas no caben, se corta lo antiguo, no lo de ahora.
        StringBuilder out = new StringBuilder();
        if (!typed.isEmpty()) out.append("✍ ").append(typed, 0, typedShown).append(typedShown < typed.length() ? "▍" : "");
        java.util.Iterator<String> newest = feed.descendingIterator();
        while (newest.hasNext()) out.append(out.length() == 0 ? "" : "\n").append(newest.next());
        feedView.setText(out.length() == 0 ? "Esperando a que Salve haga algo…" : out.toString());
    }
    private static String shortText(String value, int max) {
        String v = value == null ? "" : FastText.collapseSpaces(value).trim();
        return v.length() <= max ? v : v.substring(0, max - 1) + "…";
    }
    private String engineName(String question) {
        try {
            String id = WebSearchSettings.load(this, question).id;
            switch (id) { case "google": return "Google"; case "bing": return "Bing"; case "duckduckgo": return "DuckDuckGo"; case "brave": return "Brave"; default: return id; }
        } catch (RuntimeException unknown) { return "internet"; }
    }
    private long webAttempt;
    @SuppressWarnings("SetJavaScriptEnabled") private void createWebView() {
        web = new WebView(this);
        webAttempt = recovery.generation();
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true); settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false); settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false); settings.setSupportMultipleWindows(false);
        // Solo la reproducción pedida a Salve («pon música…») puede sonar sin tocar la pantalla.
        settings.setMediaPlaybackRequiresUserGesture(mediaQuery == null); settings.setGeolocationEnabled(false); settings.setSaveFormData(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setOnTouchListener((v, event) -> { if (!authorizedOwner()) return true; if (event.getActionMasked() == MotionEvent.ACTION_DOWN) { recovery.userInteraction(); webAttempt = recovery.generation(); paused = false; focus(); } return false; });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest request) { request.deny(); }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) { callback.onReceiveValue(null); report("Para adjuntar archivos, abre la página en tu navegador."); return true; }
        });
        web.setDownloadListener((url, agent, disposition, type, length) -> report("Para descargar este archivo, abre la página en tu navegador."));
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!browserRequestAllowed(view)) return true;
                String url = request.getUrl().toString();
                if (request.isForMainFrame()) recovery.navigation(request.getMethod(), url);
                if (MobileBrowserPolicy.embeddedAllowed(url)) return false;
                if (request.isForMainFrame()) {
                    externalTarget = MobileBrowserPolicy.allowed(url) ? url : null;
                    report(externalTarget != null ? "Página fuera del navegador acotado. Pulsa Abrir navegador si deseas visitarla."
                            : "Dirección no compatible con esta ventana.");
                }
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (!browserRequestAllowed(view)) return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
                String url = request.getUrl().toString();
                if (request.isForMainFrame()) recovery.navigation(request.getMethod(), url);
                if (MobileBrowserPolicy.embeddedDestination(url)) return null;
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                if (!browserRequestAllowed(view)) return;
                pageFailed = false;
                if (!MobileBrowserPolicy.embeddedAllowed(url)) { pageFailed = true; view.stopLoading(); recovery.failed(false); report("Dirección no compatible con esta ventana."); return; }
                recovery.started(webAttempt, url);
                pageRevision++;
                if (!url.equals(recovery.url())) recovery.navigation("UNKNOWN", url);
                report("Cargando · " + Uri.parse(url).getHost());
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (!browserRequestAllowed(view) || pageFailed || recovery.state() == BrowserRecovery.State.WAITING_NETWORK
                        || recovery.state() == BrowserRecovery.State.FAILED) return;
                if (!java.util.Objects.equals(view.getUrl(), url) || !recovery.ready(webAttempt, url)) return;
                if (pendingImages != null) { imagesPageReady(url); return; }
                if (mediaQuery != null && mediaAutoplay && videoPage(url, "/results")) { mediaAttempts = 0; findFirstVideo(); return; }
                if (mediaQuery != null && videoPage(url, "/watch")) { startVideo(); return; }
                report("Página cargada · " + Uri.parse(url).getHost() + ". Puedes abrir los resultados. Si pide verificación, complétala aquí o en tu navegador.");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (!browserRequestAllowed(view) || !request.isForMainFrame()
                        || !recovery.current(webAttempt, request.getUrl().toString())) return;
                pageFailed = true;
                boolean retry = error.getErrorCode() == ERROR_HOST_LOOKUP || error.getErrorCode() == ERROR_CONNECT || error.getErrorCode() == ERROR_TIMEOUT;
                recovery.failed(retry); nextRetry = SystemClock.elapsedRealtime() + 3000;
                if (pendingImages != null && !retry) finishImages(null, "Google Imágenes no cargó");
                report(recovery.state() == BrowserRecovery.State.WAITING_NETWORK ? "Conexión interrumpida. Recuperaré esta búsqueda si vuelve la red (máximo 2 intentos)." : "No se pudo cargar esta página. Puedes volver a buscar o abrir el navegador.");
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (browserRequestAllowed(view) && request.isForMainFrame() && recovery.current(webAttempt, request.getUrl().toString())) {
                    pageFailed = true; recovery.failed(false); report("El sitio respondió HTTP " + response.getStatusCode() + ". No repetiré esta petición automáticamente.");
                    if (pendingImages != null) finishImages(null, response.getStatusCode() == 429
                            ? "Google pidió verificación (puedes completarla en la ventana)" : "Google respondió HTTP " + response.getStatusCode());
                }
            }
            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel(); if (browserRequestAllowed(view) && recovery.current(webAttempt, error.getUrl())) { pageFailed = true; recovery.failed(false); report("El certificado HTTPS no es válido. Carga detenida."); }
            }
            @Override public void onFormResubmission(WebView view, Message dontResend, Message resend) {
                dontResend.sendToTarget();
                if (view == web) { recovery.pause(); pageFailed = true; report("Formulario no reenviado. Revisa su estado en la página."); }
            }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view == web) { recovery.pause(); paused = true; web = null; browserPage.removeView(view); view.destroy(); report("Android cerró el navegador de la ventana, posiblemente por memoria. Pulsa Buscar para volver a abrirlo."); }
                return true;
            }
        });
        browserPage.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        web.setVisibility(compact && !browsing ? View.GONE : View.VISIBLE);
    }
    private void search() {
        if (!authorizedOwner() || reviewing) { report("Termina la acción pendiente y desbloquea el móvil para buscar."); return; }
        try {
            mediaQuery = null; // Una búsqueda normal nunca reproduce sola.
            finishImages(null, "empezó otra búsqueda en la ventana");
            String value = query.getText().toString();
            String url = MobileBrowserPolicy.searchUrl(WebSearchSettings.load(this, value), value);
            if (!MobileBrowserPolicy.embeddedAllowed(url)) {
                externalTarget = url; recovery.pause();
                report("Buscador o página externo. Pulsa Abrir navegador para continuar."); return;
            }
            disposeBrowser(); createWebView(); // Isolates callbacks from the old search and any old forms.
            paused = false; pageFailed = false;
            recovery.begin(url, online(), SystemClock.elapsedRealtime());
            webAttempt = recovery.generation(); externalTarget = null;
            browsing = true; tab(true); collapse(false); releaseFocus(); applyMode();
            if (recovery.state() == BrowserRecovery.State.LOADING) web.loadUrl(url);
            else report("Sin conexión. Buscaré cuando vuelva la red durante los próximos 2 minutos.");
        } catch (IllegalArgumentException invalid) { report(invalid.getMessage()); }
        catch (RuntimeException unavailable) { recovery.pause(); report("No pude iniciar WebView. Comprueba que Android System WebView esté instalado y actualizado."); }
    }
    /**
     * Google Imágenes en la ventana, para que Salve mire referencias como una persona: abre la
     * búsqueda, espera a que se vean las miniaturas y se las pasa. Bryan ve lo mismo que ella.
     */
    private void lookAtImages(String subject, salve.core.web.SearchLive.ImagesCallback callback) {
        if (destroyed || query == null) { callback.done(null, "la ventana está cerrada"); return; }
        if (!authorizedOwner() || reviewing) { callback.done(null, "el móvil está bloqueado o hay una acción pendiente"); return; }
        finishImages(null, "otra búsqueda de imágenes la sustituyó");
        String url;
        try { url = salve.core.web.GoogleImages.url(subject); }
        catch (IllegalArgumentException invalid) { callback.done(null, invalid.getMessage()); return; }
        if (!MobileBrowserPolicy.allowed(url)) { callback.done(null, "la ventana no puede abrir Google Imágenes"); return; }
        try {
            mediaQuery = null; readings.clear(); readingUrls.clear(); showReadings();
            disposeBrowser(); createWebView();
            paused = false; pageFailed = false;
            pendingImages = callback; imagesAttempts = 0;
            recovery.begin(url, online(), SystemClock.elapsedRealtime());
            webAttempt = recovery.generation(); externalTarget = null;
            browsing = true; tab(true); collapse(false); releaseFocus(); applyMode();
            query.setText(subject);
            feed("🖼 Miro Google Imágenes: «" + shortText(subject, 60) + "»");
            main.postDelayed(imagesTimeout, 20_000);
            if (recovery.state() == BrowserRecovery.State.LOADING) web.loadUrl(url);
            else finishImages(null, "sin conexión");
        } catch (RuntimeException unavailable) { finishImages(null, "no pude abrir el navegador de la ventana"); }
    }
    private void imagesPageReady(String url) {
        switch (salve.core.web.GoogleImages.blocker(url)) {
            case VERIFICATION:
                feed("⚠ Google pide verificación. Si quieres, complétala aquí.");
                finishImages(null, "Google pidió verificación (puedes completarla en la ventana)"); return;
            case CONSENT:
                feed("⚠ Google pregunta por las cookies. Elige en la ventana y vuelve a pedírmelo.");
                finishImages(null, "Google pidió aceptar o rechazar cookies en la ventana"); return;
            case NONE:
                report("Mirando las miniaturas de Google Imágenes…");
                main.removeCallbacks(collectImages);
                main.postDelayed(collectImages, 900); // las miniaturas terminan de pintarse tras cargar
                return;
            default:
                finishImages(null, "Google llevó a otra página");
        }
    }
    /** Lee las miniaturas visibles; si aún no hay suficientes, espera un poco y vuelve a mirar. */
    private void collectImages() {
        WebView view = web;
        if (!browserRequestAllowed(view) || pendingImages == null) return;
        final long revision = pageRevision;
        final String expectedUrl = view.getUrl();
        view.evaluateJavascript(salve.core.web.GoogleImages.COLLECT_JS, value -> {
            if (!browserRequestAllowed(view) || pendingImages == null || revision != pageRevision || !java.util.Objects.equals(expectedUrl, view.getUrl())) return;
            salve.core.web.GoogleImages.Page page = salve.core.web.GoogleImages.parse(value);
            if (page.spots.size() < 4 && ++imagesAttempts < 6) { main.postDelayed(collectImages, 700); return; }
            java.util.List<salve.core.web.SearchLive.Thumb> thumbs = thumbs(view, page);
            if(!browserRequestAllowed(view)) return;
            feed(thumbs.isEmpty() ? "⚠ No veo miniaturas en Google Imágenes" : "👁 Veo " + thumbs.size() + " miniaturas en Google Imágenes");
            finishImages(thumbs, thumbs.isEmpty() ? "no vi miniaturas en la página" : null);
        });
    }
    /** Cada miniatura: la incrustada en la página o, si no la hay, recortada de lo que se ve en pantalla. */
    private java.util.List<salve.core.web.SearchLive.Thumb> thumbs(WebView view, salve.core.web.GoogleImages.Page page) {
        java.util.List<salve.core.web.SearchLive.Thumb> out = new java.util.ArrayList<>();
        android.graphics.Bitmap screen = null;
        try {
            for (salve.core.web.GoogleImages.Spot spot : page.spots) {
                if (out.size() >= 8) break;
                byte[] bytes = spot.bytes;
                if (bytes == null && page.viewportW > 0 && spot.visible(page.viewportW, page.viewportH)) {
                    if (screen == null) screen = capture(view);
                    if (screen != null) bytes = crop(screen, spot, view.getWidth() / page.viewportW);
                }
                if (bytes != null) out.add(new salve.core.web.SearchLive.Thumb(spot.index, spot.alt, spot.href, bytes));
            }
        } finally { if (screen != null) screen.recycle(); }
        return out;
    }
    /** Lo que la ventana enseña ahora mismo, como una captura. */
    private android.graphics.Bitmap capture(WebView view) {
        if (view.getWidth() <= 0 || view.getHeight() <= 0 || view.getVisibility() != View.VISIBLE) return null;
        try {
            android.graphics.Bitmap shot = android.graphics.Bitmap.createBitmap(view.getWidth(), view.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            view.draw(new android.graphics.Canvas(shot));
            return shot;
        } catch (RuntimeException | OutOfMemoryError unavailable) { return null; }
    }
    private static byte[] crop(android.graphics.Bitmap screen, salve.core.web.GoogleImages.Spot spot, float scale) {
        int x = Math.max(0, Math.round(spot.x * scale)), y = Math.max(0, Math.round(spot.y * scale));
        int w = Math.min(screen.getWidth() - x, Math.round(spot.w * scale)), h = Math.min(screen.getHeight() - y, Math.round(spot.h * scale));
        if (w < 24 || h < 24) return null;
        android.graphics.Bitmap part = null;
        try {
            part = android.graphics.Bitmap.createBitmap(screen, x, y, w, h);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            part.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            return out.toByteArray();
        } catch (RuntimeException | OutOfMemoryError unavailable) { return null; }
        finally { if (part != null && part != screen) part.recycle(); }
    }
    private void finishImages(java.util.List<salve.core.web.SearchLive.Thumb> thumbs, String problem) {
        salve.core.web.SearchLive.ImagesCallback callback = pendingImages;
        pendingImages = null;
        main.removeCallbacks(imagesTimeout); main.removeCallbacks(collectImages);
        if (callback != null) callback.done(thumbs == null ? java.util.Collections.emptyList() : thumbs, problem);
    }
    private void showReadings() {
        if (trace == null) return;
        trace.setVisibility(View.GONE); // las fuentes tocables de abajo ya lo enseñan
        trace.setText(readings.isEmpty() ? "" : "Salve está leyendo:\n" + String.join("\n", readings));
        if (sourcesBox == null) return;
        sourcesBox.removeAllViews();
        java.util.Iterator<String> urls = readingUrls.iterator();
        for (String line : readings) {
            String url = urls.hasNext() ? urls.next() : null;
            TextView item = message(sourcesBox, line); item.setTextSize(12); item.setMaxLines(1);
            item.setEllipsize(android.text.TextUtils.TruncateAt.END); item.setTextColor(Color.rgb(140, 210, 230));
            item.setPadding(dp(2), dp(3), dp(2), dp(3));
            if (url != null) item.setOnClickListener(v -> openSource(url));
        }
    }
    /** Abre aquí una de las páginas que leyó Salve, para revisarla juntos. */
    private void openSource(String url) {
        if (!authorizedOwner() || !MobileBrowserPolicy.allowed(url) || reviewing) return;
        if (!MobileBrowserPolicy.embeddedAllowed(url)) {
            externalTarget = url; recovery.pause();
            report("Fuente externa. Pulsa Abrir navegador para revisarla."); return;
        }
        try {
            mediaQuery = null; disposeBrowser(); createWebView(); paused = false; pageFailed = false;
            recovery.begin(url, online(), SystemClock.elapsedRealtime());
            webAttempt = recovery.generation(); externalTarget = null;
            browsing = true; applyMode();
            if (recovery.state() == BrowserRecovery.State.LOADING) web.loadUrl(url);
        } catch (RuntimeException unavailable) { report("No pude abrir esa página aquí."); }
    }
    /** YouTube en la ventana: busca y, si se pidió reproducir, abre el primer vídeo. */
    private void playMedia(String value, boolean autoplay) {
        if (!authorizedOwner() || reviewing) { report("Desbloquea el móvil para poner música."); return; }
        String url = salve.core.web.MediaRequest.searchUrl(value);
        finishImages(null, "la ventana pasó a reproducir música");
        mediaQuery = value; mediaAutoplay = autoplay; readings.clear(); showReadings();
        disposeBrowser(); createWebView();
        paused = false; pageFailed = false;
        recovery.begin(url, online(), SystemClock.elapsedRealtime());
        webAttempt = recovery.generation(); externalTarget = null;
        browsing = true; tab(true); collapse(false); releaseFocus(); applyMode(); query.setText(value);
        if (recovery.state() == BrowserRecovery.State.LOADING) { web.loadUrl(url); report("Buscando en YouTube: " + value); }
        else report("Sin conexión. Pondré «" + value + "» cuando vuelva la red.");
    }
    private static boolean videoPage(String url, String path) {
        if (!MobileBrowserPolicy.embeddedAllowed(url)) return false;
        Uri uri = Uri.parse(url);
        return ("m.youtube.com".equals(uri.getHost()) || "www.youtube.com".equals(uri.getHost()) || "youtube.com".equals(uri.getHost()))
                && path.equals(uri.getPath());
    }
    /** Los resultados de YouTube se dibujan tras cargar: se reintenta unos segundos. */
    private void findFirstVideo() {
        WebView view = web;
        if (!browserRequestAllowed(view) || mediaQuery == null || !videoPage(view.getUrl(), "/results")) return;
        final long attempt = webAttempt;
        view.evaluateJavascript("(function(){var a=document.querySelector('a[href*=\"/watch?v=\"]');return a?a.getAttribute('href'):'';})()", value -> {
            if (!browserRequestAllowed(view) || mediaQuery == null || webAttempt != attempt || !videoPage(view.getUrl(), "/results")) return;
            String id = salve.core.web.MediaRequest.videoId(value == null ? "" : value.replace("\\u0026", "&").replace("\"", ""));
            if (id != null) { report("Abriendo el primer resultado de «" + mediaQuery + "»…"); view.loadUrl("https://m.youtube.com/watch?v=" + id); return; }
            if (++mediaAttempts < 12) main.postDelayed(this::findFirstVideo, 700);
            else report("Estos son los resultados de «" + mediaQuery + "». Toca el que quieras.");
        });
    }
    private void startVideo() {
        WebView view = web;
        if (view == null) return;
        final long revision = pageRevision;
        final long attempt = webAttempt;
        if (!browserRequestAllowed(view) || !mediaAutoplay) return;
        report("Vídeo abierto; esperando confirmación de reproducción.");
        main.postDelayed(() -> {
            if (!browserRequestAllowed(view) || attempt != webAttempt || revision != pageRevision) return;
            view.evaluateJavascript("(function(){var v=document.querySelector('video');return v&&!v.paused&&!v.ended&&v.readyState>=2?'playing':'';})()", value -> {
                if (!browserRequestAllowed(view) || revision != pageRevision || attempt != webAttempt) return;
                report("\"playing\"".equals(value) ? "Reproducción confirmada." : "Vídeo abierto. Pulsa reproducir en la página.");
            });
        }, 1500);
    }
    private void observeEnvironment() {
        connectivity = getSystemService(ConnectivityManager.class);
        if (connectivity != null) try { connectivity.registerDefaultNetworkCallback(network); networkRegistered = true; } catch (RuntimeException ignored) { }
        IntentFilter filter = new IntentFilter(); filter.addAction(Intent.ACTION_SCREEN_OFF); filter.addAction(Intent.ACTION_SCREEN_ON); filter.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(screen, filter);
        receiverRegistered = true; main.post(clock);
    }
    private boolean online() {
        ConnectivityManager cm = connectivity == null ? getSystemService(ConnectivityManager.class) : connectivity;
        if (cm == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }
    private boolean currentControlOwner() {
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
        long owner = identity.session().generation();
        if (identity.privateAccess() && owner == controlsOwner) return true;
        if (controlsOwner >= 0) {
            pause();
            main.removeCallbacks(typer); typed = ""; typedShown = 0; drafting = false;
            feed.clear(); readings.clear(); readingUrls.clear(); mediaQuery = null; externalTarget = null;
            if (query != null) query.setText("");
            disposeBrowser(); showReadings(); renderFeed();
        }
        controlRevision++; pageRevision++;
        controlsOwner = identity.privateAccess() ? owner : -1;
        pendingOwner = -1; pendingText = ""; observationOwner = -1;
        if (text != null) text.setText("");
        if (label != null) label.setText("");
        if (observation != null) observation.setText("");
        if (reviewing && SalveAccessibilityService.getInstance() != null)
            SalveAccessibilityService.getInstance().cancelarConfirmacion();
        return false;
    }

    private void tick() {
        if (destroyed || panel == null) return;
        currentControlOwner();
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
        if (!identity.privateAccess() || observationOwner >= 0 && observationOwner != identity.session().generation()) {
            if (observation != null) observation.setText("");
            observationOwner = -1;
            pendingText = "";
            if (reviewing && SalveAccessibilityService.getInstance() != null)
                SalveAccessibilityService.getInstance().cancelarConfirmacion();
        }
        if (web == null || !authorizedOwner()) return;
        long now = SystemClock.elapsedRealtime();
        if (recovery.timedOut(now)) {
            pageFailed = true; recovery.failed(true); web.stopLoading(); nextRetry = now + 3000;
            report(recovery.state() == BrowserRecovery.State.WAITING_NETWORK ? "La carga agotó 25 segundos. Revisando la conexión para recuperar la búsqueda." : "La carga agotó 25 segundos. Pulsa Buscar para iniciar otra búsqueda.");
        }
        if (recovery.state() == BrowserRecovery.State.WAITING_NETWORK && now >= nextRetry) {
            if (recovery.retry(online(), now)) {
                // New view means delayed callbacks from a failed attempt cannot complete the next one.
                disposeBrowser();
                try { createWebView(); pageFailed = false; report("Recuperando búsqueda · intento " + recovery.retries() + "/2"); web.loadUrl(recovery.url()); }
                catch (RuntimeException unavailable) { recovery.pause(); report("No pude recuperar WebView. Pulsa Buscar para intentarlo de nuevo."); }
            } else if (recovery.state() == BrowserRecovery.State.FAILED) report("Recuperación detenida. Pulsa Buscar cuando quieras iniciar una nueva búsqueda.");
        }
    }
    private void pause() {
        main.removeCallbacks(typer); typed = ""; typedShown = 0; drafting = false;
        paused = true; controlRevision++; pageRevision++; recovery.pause(); if (web != null) web.stopLoading(); pendingText = "";
        mediaAutoplay = false;
        finishImages(null, "pausaste la ventana");
        SalveAccessibilityService service = SalveAccessibilityService.getInstance();
        if (reviewing && service != null) service.cancelarConfirmacion();
        if (reviewing) { reviewing = false; if (!destroyed) try { attach(); } catch (RuntimeException unavailable) { stopSelf(); } }
        releaseFocus(); report("Panel pausado. Búsqueda y acción pendiente detenidas; pulsa Buscar para empezar de nuevo.");
    }
    private void actOnApp(boolean writing) {
        if (!currentControlOwner() || writing && pendingOwner != controlsOwner) { report("La preparación no sigue vigente. Selecciónala de nuevo."); return; }
        String payload = writing ? pendingText : label.getText().toString().trim();
        if (payload.isEmpty()) { report(writing ? "Pulsa Preparar texto antes de seleccionar el campo de destino." : "Escribe la etiqueta exacta del botón."); return; }
        withApp(service -> {
            String destination = service.getActivePackageName();
            if (destination == null || getPackageName().equals(destination)) { restorePanel(); report("Abre la app de destino y selecciona su campo; después repite la revisión."); return; }
            String description = writing ? "Reemplazar el campo seleccionado por:\n\n" + payload
                    : "Tocar el botón exacto «" + payload + "».\nSi es Enviar, comprueba el destinatario y el mensaje visibles en la aplicación. El toque puede enviar el mensaje.";
            salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
            long owner = identity.session().generation();
            salve.core.devicecontrol.ScreenActionReceipt.Binding receipt = SalveAccessibilityService.bind(
                    writing ? salve.core.devicecontrol.ScreenActionReceipt.Operation.FOCUSED_WRITE
                            : salve.core.devicecontrol.ScreenActionReceipt.Operation.EXACT_CLICK,
                    destination, writing ? "" : payload, writing ? payload : "", 0, 0);
            service.solicitarConfirmacion(receipt, description, -1, approved -> {
                if (destroyed) return;
                if (!reviewing || locked() || !identity.privateAccess() || owner != identity.session().generation()) {
                    service.cancelarConfirmacion(); restorePanel(); report("Sesión modificada; acción revocada."); return;
                }
                boolean accepted = false;
                if (approved) accepted = writing ? service.escribirTextoEnPantalla(receipt, destination, payload) : service.tocarTextoExacto(receipt, destination, payload, null);
                if (approved) { if (writing) { pendingText = ""; pendingOwner = -1; } else label.setText(""); }
                restorePanel();
                report(!approved ? "Revisión cancelada, caducada o pantalla modificada. Selecciona de nuevo el destino y revisa otra vez."
                        : accepted ? "Android aceptó la acción. Comprueba el resultado en la aplicación. No se repetirá automáticamente."
                        : "No pude aplicar la acción: cambió el destino, falta un campo o la etiqueta no es única. Vuelve a preparar y revisar.");
            });
        });
    }
    private void readScreen() {
        withApp(service -> {
            salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
            long owner = identity.session().generation();
            String result = service.escanearPantallaParaLLM();
            restorePanel();
            if (!identity.privateAccess() || owner != identity.session().generation() || locked()) return;
            observationOwner = owner;
            observation.setText(result);
            report("Lectura solicitada; el texto es efímero y se elimina al cambiar de sesión.");
        });
    }
    private void global(int action) {
        withApp(service -> { boolean accepted = service.ejecutarAccionGlobal(action); restorePanel(); report(accepted ? "Android aceptó la navegación." : "Control pausado, móvil bloqueado o acción no disponible."); });
    }
    private void withApp(java.util.function.Consumer<SalveAccessibilityService> action) {
        if (reviewing) return;
        if (!currentControlOwner()) { report("Verifica al propietario y vuelve a solicitarlo."); return; }
        SalveAccessibilityService service = SalveAccessibilityService.getInstance();
        if (service == null || !service.isControlEnabled()) { report("Activa Sistema Motor de Salve en Accesibilidad y los controles en Mi móvil."); return; }
        if (locked()) return;
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
        if (!identity.privateAccess()) { report("Verifica al propietario antes de usar la pantalla."); return; }
        final long owner = identity.session().generation();
        releaseFocus();
        final long expectedEpoch = service.screenEpoch();
        final String expectedPackage = service.getActivePackageName();
        final int expectedWindow = service.getActiveWindowId();
        if (expectedPackage == null || expectedWindow < 0 || getPackageName().equals(expectedPackage)) {
            report("Selecciona una ventana de destino primero."); return;
        }
        reviewing = true; paused = false; final long revision = ++controlRevision; releaseFocus(); detach();
        // Our overlay must not become the destination. The existing guard re-reads app/window/focus.
        main.postDelayed(() -> {
            if (destroyed || revision != controlRevision) return;
            if (locked() || !reviewing || paused || !identity.privateAccess() || owner != identity.session().generation()
                    || expectedEpoch != service.screenEpoch()
                    || !expectedPackage.equals(service.getActivePackageName()) || expectedWindow != service.getActiveWindowId()
                    || SalveAccessibilityService.getInstance() != service) { restorePanel(); report("La app o el servicio dejó de estar disponible. Repite la revisión."); return; }
            try { action.accept(service); } catch (RuntimeException unavailable) { restorePanel(); report("La pantalla dejó de estar disponible. No repito la acción."); }
        }, 250);
    }
    private void restorePanel() {
        reviewing = false;
        if (!destroyed) try { attach(); visibility(); } catch (RuntimeException unavailable) { stopSelf(); }
    }
    private void externalBrowser() {
        if(!authorizedOwner()) return;
        String url = externalTarget != null ? externalTarget : web == null ? "" : web.getUrl();
        if (!MobileBrowserPolicy.allowed(url)) { report("Primero abre una búsqueda HTTPS."); return; }
        try { recovery.pause(); startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); collapse(true); }
        catch (RuntimeException unavailable) { report("No hay un navegador disponible para esta página."); }
    }
    private void openDevices() {
        try { releaseFocus(); collapse(true); startActivity(new Intent(this, DeviceControlActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (RuntimeException unavailable) { report("No pude abrir Mi móvil."); }
    }
    private boolean locked() {
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        PowerManager power = getSystemService(PowerManager.class);
        return keyguard == null || keyguard.isKeyguardLocked() || power == null || !power.isInteractive();
    }
    private void visibility() {
        if (panel == null) return;
        boolean hidden = locked() || !salve.core.identity.IdentityManager.get(this).privateAccess();
        if (hidden) {
            if (observation != null) observation.setText("");
            observationOwner = -1;
            pendingText = "";
            SalveAccessibilityService service = SalveAccessibilityService.getInstance();
            if (reviewing && service != null) service.cancelarConfirmacion();
        }
        panel.setVisibility(hidden ? View.GONE : View.VISIBLE);
        if (hidden) { currentControlOwner(); pause(); if (web != null) web.onPause(); }
        else if (web != null) web.onResume();
    }
    private void focus() {
        if (layout == null || !added) return;
        layout.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE; update();
    }
    private void releaseFocus() {
        if (layout == null) return;
        InputMethodManager input = getSystemService(InputMethodManager.class);
        if (input != null && panel != null) input.hideSoftInputFromWindow(panel.getWindowToken(), 0);
        panel.clearFocus(); layout.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE; update();
    }
    private void tab(boolean browser) { browserPage.setVisibility(browser ? View.VISIBLE : View.GONE); controlPage.setVisibility(browser ? View.GONE : View.VISIBLE); releaseFocus(); }
    private void collapse(boolean value) { collapsed = value; body.setVisibility(value ? View.GONE : View.VISIBLE); releaseFocus(); bounds(); update(); }
    private void bounds() {
        android.util.DisplayMetrics metrics = new android.util.DisplayMetrics(); manager.getDefaultDisplay().getRealMetrics(metrics);
        int left = 0, top = dp(28), right = 0, bottom = dp(32), width = metrics.widthPixels, height = metrics.heightPixels;
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowMetrics current = manager.getCurrentWindowMetrics(); Rect area = current.getBounds(); width = area.width(); height = area.height();
            android.graphics.Insets bars = current.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            left = bars.left; top = bars.top; right = bars.right; bottom = bars.bottom;
        }
        int w = collapsed ? 270 : compact ? 280 : 350;
        int h = collapsed ? 60 : compact ? (browsing ? 430 : 200) : 530;
        layout.width = Math.min(dp(w), Math.max(dp(100), width - left - right));
        layout.height = Math.min(dp(h), Math.max(dp(60), height - top - bottom));
        layout.x = Math.max(left, Math.min(layout.x, width - right - layout.width));
        layout.y = Math.max(top, Math.min(layout.y, height - bottom - layout.height));
    }
    private void installDrag(View handle) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            float x, y; int startX, startY;
            @Override public boolean onTouch(View view, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) { x = event.getRawX(); y = event.getRawY(); startX = layout.x; startY = layout.y; releaseFocus(); return true; }
                if (event.getActionMasked() == MotionEvent.ACTION_MOVE) { layout.x = startX + Math.round(event.getRawX() - x); layout.y = startY + Math.round(event.getRawY() - y); bounds(); update(); return true; }
                return event.getActionMasked() == MotionEvent.ACTION_UP;
            }
        });
    }
    private void attach() { if (!added && !destroyed) { manager.addView(panel, layout); added = true; } }
    private void detach() { if (added) { try { manager.removeView(panel); } catch (RuntimeException ignored) { } added = false; } }
    private void update() { if (added && !destroyed) try { manager.updateViewLayout(panel, layout); } catch (RuntimeException gone) { stopSelf(); } }
    private void report(String value) {
        if (status == null || destroyed) return;
        status.setText(value);
        // En directo no se ve la línea de estado: los problemas pasan a lo que hace.
        if (compact && value != null && REGEX_1.matcher(value).matches())
            feed("⚠ " + shortText(value, 110));
    }
    private LinearLayout column() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.VERTICAL); return view; }
    private LinearLayout row(LinearLayout parent) { LinearLayout view = new LinearLayout(this); parent.addView(view, new LinearLayout.LayoutParams(-1, -2)); return view; }
    private TextView message(LinearLayout parent, String text) { TextView view = new TextView(this); view.setText(text); view.setTextColor(Color.WHITE); view.setTextSize(14); parent.addView(view); return view; }
    private EditText input(LinearLayout parent, String hint, int max) {
        EditText view = new EditText(this); view.setTextColor(Color.WHITE); view.setHintTextColor(Color.LTGRAY); view.setHint(hint); view.setTextSize(14); view.setMaxLines(2);
        view.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)}); view.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        view.setOnTouchListener((v, event) -> { if (event.getActionMasked() == MotionEvent.ACTION_DOWN) focus(); return false; });
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2)); return view;
    }
    private Button button(LinearLayout parent, String text, Runnable action) {
        Button button = new Button(this); button.setText(text); button.setAllCaps(false); button.setTextSize(12); button.setMinWidth(0); button.setMinimumWidth(0); button.setPadding(dp(3), 0, dp(3), 0);
        button.setOnClickListener(v -> action.run());
        parent.addView(button, parent.getOrientation() == LinearLayout.HORIZONTAL ? new LinearLayout.LayoutParams(0, dp(48), 1) : new LinearLayout.LayoutParams(-1, dp(48)));
        return button;
    }
    private void disposeBrowser() {
        WebView old = web; web = null;
        if (old != null) { browserPage.removeView(old); old.stopLoading(); old.destroy(); }
    }
    @Override public void onConfigurationChanged(Configuration configuration) { super.onConfigurationChanged(configuration); if (layout != null) { bounds(); update(); } }
    @Override public void onDestroy() {
        finishImages(null, "la ventana se cerró");
        destroyed = true; main.removeCallbacksAndMessages(null); recovery.pause(); salve.core.web.SearchLive.unregister(live);
        if (receiverRegistered) unregisterReceiver(screen);
        if (networkRegistered) try { connectivity.unregisterNetworkCallback(network); } catch (RuntimeException ignored) { }
        if (reviewing && SalveAccessibilityService.getInstance() != null) SalveAccessibilityService.getInstance().cancelarConfirmacion();
        detach(); disposeBrowser(); pendingText = ""; stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy();
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
