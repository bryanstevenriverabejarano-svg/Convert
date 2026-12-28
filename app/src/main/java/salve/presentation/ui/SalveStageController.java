package salve.presentation.ui;

import android.content.Context;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.salve.app.R;
import java.util.ArrayList;
import salve.avatar.AvatarView;
import salve.sketch.SketchLibrary;
import salve.sketch.SketchProtocol;
import salve.sketch.SketchScene;
import salve.sketch.SketchView;
import salve.sketch.Sketches;
import salve.sketch.StoryIllustrator;

/** Presentation-only state. The conversation engine remains the single owner of memory and voice. */
final class SalveStageController {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("^\\n+|\\n+$");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("\\s*\\[\\[salve_draw:[^\\]]*\\]\\]\\s*");

    private final AppCompatActivity activity;
    private final View stage, scrim, chat, options, reflections;
    private final EditText composer;
    private final TextView transcript, caption;
    private final NestedScrollView scroll;
    private final BottomSheetBehavior<View> chatBehavior, optionsBehavior;
    private final ArrayList<String> messages = new ArrayList<>();
    private final java.util.Map<Long, java.io.File> pdfAttachments = new java.util.HashMap<>();
    private final java.util.Map<Long, View> pdfCards = new java.util.HashMap<>();
    private final java.util.Map<Long, salve.core.conversation.HtmlPageDraft.Receipt> htmlAttachments = new java.util.HashMap<>();
    private final java.util.Map<Long, View> htmlCards = new java.util.HashMap<>();
    private final java.util.Map<Long, salve.core.reports.WordWorkshop.Receipt> wordAttachments = new java.util.HashMap<>();
    private final java.util.Map<Long, View> wordCards = new java.util.HashMap<>();
    private final java.util.Map<Long, salve.core.reports.ExcelWorkshop.Receipt> excelAttachments = new java.util.HashMap<>();
    private final java.util.Map<Long, View> excelCards = new java.util.HashMap<>();
    /** Hora de cada mensaje (0 = desconocida, p. ej. restaurado de una versión anterior). */
    private final ArrayList<Long> times = new ArrayList<>();
    private volatile String active = "";
    private View temporaryScene;
    private android.app.AlertDialog labImportDialog;
    private boolean keyboardWanted;
    private boolean chatFullScreen;
    private final ImageButton expandChat;
    private final View presenceBadge, presenceHalo;
    private final ImageView presenceAvatar;
    enum PresenceMode { THINKING, RESPONDING, LISTENING, SPEAKING }
    private PresenceMode voicePresence;
    private PresenceMode renderedPresence;
    private boolean presenceWasVisible;
    private ObjectAnimator presencePulse;
    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { closePanels(); }
    };

    SalveStageController(AppCompatActivity activity, Bundle saved) {
        this.activity = activity;
        stage = activity.findViewById(R.id.salveStage);
        scrim = activity.findViewById(R.id.stageScrim);
        chat = activity.findViewById(R.id.chatSheet);
        options = activity.findViewById(R.id.optionsSheet);
        reflections = activity.findViewById(R.id.panelReflexion);
        composer = activity.findViewById(R.id.inputChat);
        transcript = activity.findViewById(R.id.chatTranscript);
        caption = activity.findViewById(R.id.salveCaption);
        scroll = activity.findViewById(R.id.chatScroll);
        expandChat = activity.findViewById(R.id.btnExpandChat);
        presenceBadge = activity.findViewById(R.id.chatPresenceBadge);
        presenceHalo = activity.findViewById(R.id.chatPresenceHalo);
        presenceAvatar = activity.findViewById(R.id.chatPresenceAvatar);
        chatBehavior = configure(chat, "chat");
        optionsBehavior = configure(options, "options");
        activity.getOnBackPressedDispatcher().addCallback(activity, back);
        // Cuando el repertorio de trazos termina de cargar, los dibujos pendientes aparecen.
        Runnable sketchesChanged = () -> { if (!activity.isFinishing()) renderMessages(); };
        Sketches.addListener(sketchesChanged);
        activity.getLifecycle().addObserver(new androidx.lifecycle.DefaultLifecycleObserver() {
            @Override public void onDestroy(androidx.lifecycle.LifecycleOwner owner) {
                Sketches.removeListener(sketchesChanged);
                if (drawingViewer != null) { drawingViewer.dismiss(); drawingViewer = null; }
                thinkingHandler.removeCallbacks(thinkingTimeout);
                publicImageHandler.removeCallbacksAndMessages(null);
                for(PublicImageCard card:publicImageCards.values())card.release();
                publicImageCards.clear();
                if (presencePulse != null) { presencePulse.cancel(); presencePulse = null; }
            }
        });
        AvatarView avatar = activity.findViewById(R.id.imagenSalve);
        avatar.setImmersiveMode(true);
        avatar.setOnClickListener(v -> showChat(true));
        // Mantener pulsada a Salve abre directamente la conversación por voz (el mismo camino que la
        // tarjeta «Conversar» del chat). El menú de opciones queda en los tres puntos de arriba.
        avatar.setOnLongClickListener(v -> {
            if(handleLiveObjectLabEars())return true;
            closePanels(); activity.findViewById(R.id.btnHablar).performClick(); return true;
        });
        caption.setOnClickListener(v -> showChat(true));
        caption.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        activity.findViewById(R.id.btnStageOptions).setOnClickListener(v -> showOptions());
        activity.findViewById(R.id.btnCloseChat).setOnClickListener(v -> closePanels());
        expandChat.setOnClickListener(v -> setChatExpanded(!chatFullScreen));
        activity.findViewById(R.id.chatDragHandle).setOnClickListener(v -> cycleChatHeight());
        // El halo se centra a la altura del pecho de Salve, sea cual sea la pantalla.
        View halo = activity.findViewById(R.id.salveHalo);
        activity.findViewById(R.id.avatarFrame).addOnLayoutChangeListener((frame, l, t, r, b, ol, ot, or, ob) ->
                halo.setTranslationY(Math.max(0, (b - t) * 0.30f - halo.getHeight() / 2f)));
        activity.findViewById(R.id.btnCloseOptions).setOnClickListener(v -> closePanels());
        activity.findViewById(R.id.btnMenuChat).setOnClickListener(v -> showChat(true));
        activity.findViewById(R.id.btnMenuVoice).setOnClickListener(v -> {
            closePanels(); activity.findViewById(R.id.btnHablar).performClick();
        });
        scrim.setOnClickListener(v -> closePanels());
        if (saved != null) {
            ArrayList<String> restored = saved.getStringArrayList("stage_messages");
            ArrayList<String> restoredPdfs = saved.getStringArrayList("stage_pdf_paths");
            ArrayList<String> restoredHtml = saved.getStringArrayList("stage_html_receipts");
                ArrayList<String> restoredWord = saved.getStringArrayList("stage_word_receipts");
                ArrayList<String> restoredExcel = saved.getStringArrayList("stage_excel_receipts");
            long[] restoredTimes = saved.getLongArray("stage_times");
            if (restored != null) {
                for (int i = 0; i < restored.size(); i++) {
                    messages.add(restored.get(i)); serials.add(++serialCounter);
                    times.add(restoredTimes != null && i < restoredTimes.length ? restoredTimes[i] : 0L);
                    if (restoredPdfs != null && i < restoredPdfs.size()) {
                        java.io.File pdf = privateReportPdf(restoredPdfs.get(i));
                        if (pdf != null) pdfAttachments.put(serialCounter, pdf);
                    }
                    if (htmlOwnerVerified() && restoredWord != null && i < restoredWord.size() && restoredWord.get(i)!=null) {
                        String[] fields = restoredWord.get(i).split("\\|",-1);
                        if (fields.length == 3) try {
                            salve.core.reports.WordWorkshop.Receipt receipt = salve.core.reports.WordWorkshop.restore(
                                    activity.getFilesDir(),fields[0],fields[1],Integer.parseInt(fields[2]));
                            wordAttachments.put(serialCounter,receipt);
                        } catch (java.io.IOException | RuntimeException ignored) { }
                    }
                    if (htmlOwnerVerified() && restoredExcel != null && i < restoredExcel.size() && restoredExcel.get(i)!=null) {
                        String[] fields = restoredExcel.get(i).split("\\|",-1);
                        if (fields.length == 3) try {
                            salve.core.reports.ExcelWorkshop.Receipt receipt = salve.core.reports.ExcelWorkshop.restore(
                                    activity.getFilesDir(),fields[0],fields[1],Integer.parseInt(fields[2]));
                            excelAttachments.put(serialCounter,receipt);
                        } catch (java.io.IOException | RuntimeException ignored) { }
                    }
                    if (htmlOwnerVerified() && restoredHtml != null && i < restoredHtml.size() && restoredHtml.get(i)!=null) {
                        String[] fields = restoredHtml.get(i).split("\\|",-1);
                        if (fields.length == 3) try {
                            salve.core.conversation.HtmlPageDraft.Receipt receipt = salve.core.conversation.HtmlPageDraft.restore(
                                    activity.getFilesDir(),fields[0],fields[1],Integer.parseInt(fields[2]));
                            htmlAttachments.put(serialCounter,receipt);
                        } catch (java.io.IOException | RuntimeException ignored) { }
                    }
                }
                restoring = true; trimMessages(); renderMessages(); restoring = false;
                updateChatExtras();
            }
            CharSequence last = saved.getCharSequence("stage_caption");
            if (last != null) caption.setText(last);
            String restorePanel = saved.getString("stage_panel", "");
            // Let the hierarchy finish restoring before positioning a sheet.
            stage.post(() -> {
                if ("chat".equals(restorePanel)) {
                    showChat(false);
                    if (saved.getBoolean("stage_chat_expanded", false)) setChatExpanded(true);
                }
                else if ("options".equals(restorePanel)) showOptions();
            });
        }
        installKeyboardInsets();
        activity.findViewById(R.id.mainLayout).addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            float density = activity.getResources().getDisplayMetrics().density;
            int usable = b - t - topInset;
            float heightDp = (usable - keyboardInset) / density;
            // BottomSheetBehavior adds its own top offset. Use height, never a top margin,
            // otherwise a relayout can push the composer below the window.
            fitSheetHeight(chat, usable);
            fitSheetHeight(options, usable - (heightDp < 480 ? 0 : Math.round(96 * density)));
            chatBehavior.setPeekHeight(Math.min(dp(290), Math.max(dp(220), Math.round(usable * 0.32f))));
            availableHeightDp = heightDp;
            updateChatExtras();
        });
        updateChrome();
    }

    private int topInset, keyboardInset;
    private boolean keyboardVisible;
    private float availableHeightDp = 700;
    
    private void updateChatExtras() {
        boolean compact = "chat".equals(active) && chatBehavior.getState() == BottomSheetBehavior.STATE_COLLAPSED;
        activity.findViewById(R.id.chatActions).setVisibility(
                !compact && !keyboardVisible && availableHeightDp >= 360 ? View.VISIBLE : View.GONE);
        activity.findViewById(R.id.chatSuggestions).setVisibility(
                !compact && !keyboardVisible && availableHeightDp >= 450
                        && SalveChatPresentationPolicy.showSuggestions(messages.size(), draft != null)
                        ? View.VISIBLE : View.GONE);
        activity.findViewById(R.id.chatResizeHint).setVisibility(
                !compact && !keyboardVisible && availableHeightDp >= 450 ? View.VISIBLE : View.GONE);
    }

    /**
     * El teclado nunca tapa lo que escribes: la app dibuja de borde a borde y mide ella misma las
     * barras del sistema y el teclado. La hoja del chat reserva abajo exactamente el alto del teclado,
     * así la caja de texto queda siempre encima y ves lo que tecleas (como en otras apps de chat).
     * Antes dependía de que Android encogiera la ventana (adjustResize), y con la hoja deslizante no
     * siempre lo hacía.
     */
    private void installKeyboardInsets() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
        View root = activity.findViewById(R.id.mainLayout);
        root.setFitsSystemWindows(false);
        float density = activity.getResources().getDisplayMetrics().density;
        int base = Math.round(16 * density);
        View overlay = activity.findViewById(R.id.downloadOverlayContainer);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            androidx.core.graphics.Insets ime = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime());
            boolean wasVisible = keyboardVisible;
            keyboardVisible = insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) && ime.bottom > bars.bottom;
            topInset = bars.top;
            chatBehavior.setExpandedOffset(bars.top);
            keyboardInset = keyboardVisible ? ime.bottom - bars.bottom : 0;
            // Con el teclado presente, la caja de texto nunca queda por debajo de media pantalla.
            if (keyboardVisible && "chat".equals(active)
                    && chatBehavior.getState() != BottomSheetBehavior.STATE_EXPANDED) {
                chatBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
            int bottom = Math.max(bars.bottom, ime.bottom);
            stage.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            chat.setPadding(base + bars.left, base, base + bars.right, base + bottom);
            options.setPadding(base + bars.left, base, base + bars.right, base + bars.bottom);
            if (reflections != null) reflections.setPadding(reflections.getPaddingLeft(), reflections.getPaddingTop(),
                    reflections.getPaddingRight(), Math.round(20 * density) + bottom);
            if (overlay != null) overlay.setPadding(bars.left, bars.top, bars.right, bottom);
            updateChatExtras();
            // Al abrir el teclado, el último mensaje sigue a la vista justo encima de lo que escribes.
            if (keyboardVisible && !wasVisible) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            v.requestLayout();
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(root);
    }

    private void fitSheetHeight(View sheet, int height) {
        ViewGroup.LayoutParams params = sheet.getLayoutParams();
        height = Math.max(0, height);
        if (params.height != height) { params.height = height; sheet.setLayoutParams(params); }
    }

    private BottomSheetBehavior<View> configure(View sheet, String name) {
        sheet.setSaveEnabled(false);
        BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
        if ("chat".equals(name)) {
            behavior.setFitToContents(false);
            behavior.setHalfExpandedRatio(0.58f);
            behavior.setExpandedOffset(topInset);
            behavior.setDraggable(true);
            behavior.setPeekHeight(dp(250));
        }
        behavior.setHideable(true);
        behavior.setSkipCollapsed(!"chat".equals(name));
        behavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        behavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            @Override public void onStateChanged(View view, int state) {
                if (state == BottomSheetBehavior.STATE_HIDDEN && active.equals(name)) {
                    active = ""; hideKeyboard(); updateChrome();
                }
                // El teclado sólo se puede abrir cuando el panel ya terminó de subir.
                if ("chat".equals(name)) {
                    if (state == BottomSheetBehavior.STATE_EXPANDED
                            || state == BottomSheetBehavior.STATE_HALF_EXPANDED
                            || state == BottomSheetBehavior.STATE_COLLAPSED) {
                        chatFullScreen = state == BottomSheetBehavior.STATE_EXPANDED;
                        updateExpandButton();
                        updateChatExtras();
                        updatePresence();
                        if (chatFullScreen && keyboardWanted) focusComposer();
                    }
                }
            }
            @Override public void onSlide(View view, float offset) { }
        });
        return behavior;
    }

    boolean hasOpenPanel() { return !active.isEmpty(); }

    void showVoiceDetails() {
        showChat(false); // en modo voz no se abre el teclado
        scroll.post(() -> scroll.smoothScrollTo(0, 0));
    }

    void setVoiceDetails(CharSequence text) {
        TextView details = activity.findViewById(R.id.voiceDetails);
        details.setText(text);
        details.setVisibility(View.VISIBLE);
    }

    void showChat(boolean keyboard) {
        boolean alreadyOpen = "chat".equals(active);
        if (!alreadyOpen) {
            closePanels();
            active = "chat";
            // El chat se abre dejando ver a Salve. Si el usuario quiere escribir,
            // se expande solo: el teclado jamás tapa el compositor.
            chatBehavior.setState(keyboard
                    ? BottomSheetBehavior.STATE_EXPANDED
                    : BottomSheetBehavior.STATE_HALF_EXPANDED);
        } else if (keyboard) {
            chatBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
        keyboardWanted = keyboard;
        updateChrome();
        scrollToEnd();
        if (keyboard) {
            composer.post(this::focusComposer);
            composer.postDelayed(this::focusComposer, 350);
        }
    }

    private void cycleChatHeight() {
        if (chatBehavior.getState() == BottomSheetBehavior.STATE_COLLAPSED) {
            setChatExpanded(false);
        } else {
            setChatExpanded(!chatFullScreen);
        }
    }

    private void setChatExpanded(boolean expanded) {
        if (!"chat".equals(active)) return;
        keyboardWanted = false;
        if (!expanded) hideKeyboard();
        chatBehavior.setState(expanded
                ? BottomSheetBehavior.STATE_EXPANDED
                : BottomSheetBehavior.STATE_HALF_EXPANDED);
    }

    private void updateExpandButton() {
        expandChat.setImageResource(chatFullScreen ? R.drawable.ic_salve_shrink : R.drawable.ic_salve_expand);
        expandChat.setContentDescription(activity.getString(chatFullScreen
                ? R.string.salve_chat_shrink : R.string.salve_chat_expand));
        TextView hint = activity.findViewById(R.id.chatResizeHint);
        hint.setText(chatFullScreen ? R.string.salve_chat_full_hint : R.string.salve_chat_drag_hint);
        hint.setCompoundDrawablesRelativeWithIntrinsicBounds(
                chatFullScreen ? R.drawable.ic_salve_chevron_down : R.drawable.ic_salve_chevron_up, 0, 0, 0);
        updateScrim();
        updatePresence();
    }

    /** Cursor en la caja de texto y teclado abierto (sólo con el chat a la vista). */
    void focusComposer() {
        if (!"chat".equals(active) || activity.isFinishing()) return;
        composer.requestFocus();
        composer.setSelection(composer.getText() == null ? 0 : composer.getText().length());
        androidx.core.view.WindowCompat.getInsetsController(activity.getWindow(), composer)
                .show(androidx.core.view.WindowInsetsCompat.Type.ime());
        InputMethodManager ime = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (ime != null) ime.showSoftInput(composer, InputMethodManager.SHOW_IMPLICIT);
    }

    private void showOptions() {
        closePanels(); active = "options";
        optionsBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        updateChrome();
    }

    void showReflections() {
        closePanels(); active = "reflections";
        reflections.setVisibility(View.VISIBLE);
        updateChrome();
    }

    void closePanels() {
        active = "";
        closeTemporaryScene();
        chatBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        optionsBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        reflections.setVisibility(View.GONE);
        keyboardWanted = false;
        hideKeyboard(); updateChrome();
    }

    private void hideKeyboard() {
        composer.clearFocus();
        InputMethodManager ime = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (ime != null) ime.hideSoftInputFromWindow(composer.getWindowToken(), 0);
    }

    private void updateChrome() {
        boolean open = !active.isEmpty();
        back.setEnabled(open);
        scrim.setVisibility(open ? View.VISIBLE : View.GONE);
        updateScrim();
        stage.setImportantForAccessibility(open ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        chat.setImportantForAccessibility("chat".equals(active) ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        options.setImportantForAccessibility("options".equals(active) ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        updateChatExtras();
        updatePresence();
    }

    /**
     * Con el chat a media pantalla Salve se ve entera y luminosa por encima (como en el diseño): la
     * cortina sigue recogiendo el toque para cerrar, pero no oscurece. En las demás hojas sí oscurece.
     */
    private void updateScrim() {
        scrim.setAlpha("chat".equals(active) && !chatFullScreen ? 0f : 1f);
    }

    /**
     * La tarjeta fija solo aparece cuando el panel cubre el escenario.
     * El pulso se vincula a estados observables del motor y del micrófono, nunca a una emoción inventada.
     */
    void setVoicePresence(PresenceMode mode) {
        voicePresence = mode;
        updatePresence();
    }

    private void updatePresence() {
        if (presenceBadge == null) return;
        boolean visible = "chat".equals(active) && chatFullScreen;
        presenceBadge.setVisibility(visible ? View.VISIBLE : View.GONE);
        PresenceMode mode = voicePresence != null ? voicePresence
                : draft != null ? PresenceMode.RESPONDING
                : activity.findViewById(R.id.thinkingRow).getVisibility() == View.VISIBLE
                ? PresenceMode.THINKING : null;
        if (mode == renderedPresence && visible == presenceWasVisible) return;
        renderedPresence = mode;
        presenceWasVisible = visible;
        if (presencePulse != null) { presencePulse.cancel(); presencePulse = null; }
        int desc = R.string.salve_presence_idle;
        if (mode == PresenceMode.THINKING) desc = R.string.salve_presence_thinking;
        else if (mode == PresenceMode.RESPONDING) desc = R.string.salve_presence_responding;
        else if (mode == PresenceMode.LISTENING) desc = R.string.salve_presence_listening;
        else if (mode == PresenceMode.SPEAKING) desc = R.string.salve_presence_speaking;
        presenceAvatar.setContentDescription(activity.getString(desc));
        presenceHalo.setAlpha(mode == null ? 0.30f : 0.75f);
        if (visible && mode != null && ValueAnimator.areAnimatorsEnabled()) {
            presencePulse = ObjectAnimator.ofFloat(presenceHalo, View.ALPHA, 0.28f, 0.95f);
            presencePulse.setDuration(1100);
            presencePulse.setRepeatCount(ValueAnimator.INFINITE);
            presencePulse.setRepeatMode(ValueAnimator.REVERSE);
            presencePulse.start();
        }
    }

    /** Borrador de Salve mientras escribe; no se guarda en el historial ni sobrevive a una recreación. */
    private String draft;

    /** Muestra (o quita, con null) lo que Salve está escribiendo ahora mismo. */
    void showDraft(String text) {
        String next = text == null || text.trim().isEmpty() ? null : text;
        if (next == null && draft == null) return;
        if (next != null) {
            // Mientras escribe un cuento, cada párrafo terminado que nombra algo dibujable se ilustra ya:
            // ella dibuja esa parte mientras sigue escribiendo la siguiente.
            SketchLibrary library = Sketches.loaded();
            if (library != null) next = StoryIllustrator.annotate(next, library, true);
        }
        if (next != null) {
            View row = activity.findViewById(R.id.thinkingRow);
            if (row != null && row.getVisibility() == View.VISIBLE) showThinking("Escribiendo…");
        }
        draft = next == null ? null : next.length() > 12000 ? next.substring(0, 12000) + "…" : next;
        updateChatExtras();
        updatePresence();
        renderMessages();
        if (draft != null) {
            String plain = plain(draft);
            caption.setText(plain.length() > 180 ? "…" + plain.substring(plain.length() - 180) : plain);
            scrollToEnd();
        }
    }

    // ───────── Salve pensando: puntos de luz y lo que hace ahora ─────────
    private final android.os.Handler thinkingHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable thinkingTimeout = this::hideThinking;

    /** Muestra que Salve está trabajando y en qué («Buscando referencias de «gorila»…»). */
    void showThinking(String status) {
        View row = activity.findViewById(R.id.thinkingRow);
        TextView label = activity.findViewById(R.id.thinkingLabel);
        if (row == null || label == null) return;
        String text = status == null || status.trim().isEmpty() ? "Pensando…" : status.trim();
        label.setText(text);
        label.setContentDescription("Salve: " + text);
        if (row.getVisibility() != View.VISIBLE) { row.setVisibility(View.VISIBLE); scrollToEnd(); }
        thinkingHandler.removeCallbacks(thinkingTimeout);
        thinkingHandler.postDelayed(thinkingTimeout, 2 * 60 * 1000L); // sin novedades en 2 min, se quita
        updatePresence();
    }

    /** Actualiza lo que hace, sólo si ya está pensando en algo que pidió Bryan. */
    void updateThinking(String status) {
        View row = activity.findViewById(R.id.thinkingRow);
        if (row != null && row.getVisibility() == View.VISIBLE) showThinking(status);
    }

    void hideThinking() {
        thinkingHandler.removeCallbacks(thinkingTimeout);
        View row = activity.findViewById(R.id.thinkingRow);
        if (row != null) row.setVisibility(View.GONE);
        updatePresence();
    }

    void appendMessage(boolean fromSalve, String text) {
        if (fromSalve) hideThinking();
        if (text == null || text.trim().isEmpty()) { if (fromSalve) { draft = null; renderMessages(); } return; }
        // Bound recreation state so a long session cannot exceed the Android Binder limit.
        String safe=fromSalve?text:salve.core.research.PublicImagePreviewProtocol.literalText(text);
        String visible = safe.length() > 12000 ? safe.substring(0, 12000) + "…" : safe;
        long serial = ++serialCounter;
        if (fromSalve) {
            // Los dibujos que ya se trazaban en el borrador continúan sin reiniciarse en el mensaje final.
            int ordinal = 0;
            java.util.Set<String> drafted = new java.util.HashSet<>();
            for (String[] seg : SketchProtocol.segments(visible)) {
                if (!"sketch".equals(seg[0])) continue;
                SketchView view = sketchViews.remove("draft:" + seg[1]);
                if (view != null) { sketchViews.put(serial + ":" + ordinal, view); drafted.add(seg[1]); }
                ordinal++;
            }
            draft = null;
            sketchViews.keySet().removeIf(id -> id.startsWith("draft:"));
            int visibleSegments = firstPendingSketch(SketchProtocol.segments(visible), drafted);
            if (visibleSegments >= 0) { reveal.put(serial, visibleSegments); paceTimeout(serial, visibleSegments); }
        }
        messages.add((fromSalve ? "Salve" : "Tú") + "\n" + visible);
        serials.add(serial);
        times.add(System.currentTimeMillis());
        trimMessages();
        updateChatExtras();
        updatePresence();
        renderMessages();
        if (fromSalve && keyboardWanted && "chat".equals(active)) composer.postDelayed(this::focusComposer, 120);
        if (fromSalve) {
            String plain = plain(text);
            caption.setText(plain.length() > 180 ? plain.substring(0, 180) + "…" : plain);
        }
        scrollToEnd();
    }

    /** Segmentos visibles al llegar: hasta el primer dibujo nuevo incluido (-1 = todo visible). */
    private static int firstPendingSketch(java.util.List<String[]> segments, java.util.Set<String> drafted) {
        for (int i = 0; i < segments.size(); i++)
            if ("sketch".equals(segments.get(i)[0]) && !drafted.contains(segments.get(i)[1]))
                return i + 1 < segments.size() ? i + 1 : -1;
        return -1;
    }

    private void trimMessages() {
        int chars = 0;
        for (String message : messages) chars += message.length();
        while (messages.size() > 40 || chars > 48000) {
            chars -= messages.remove(0).length();
            if (!times.isEmpty()) times.remove(0);
            long gone = serials.remove(0);
            reveal.remove(gone);
            pdfAttachments.remove(gone);
            pdfCards.remove(gone);
            htmlAttachments.remove(gone);
            htmlCards.remove(gone);
            wordAttachments.remove(gone);
            wordCards.remove(gone);
            excelAttachments.remove(gone);
            excelCards.remove(gone);
            String prefix = gone + ":";
            sketchViews.keySet().removeIf(id -> id.startsWith(prefix));
        }
    }

    // ───────── hilo de conversación: bloques de texto y lienzos de dibujo ─────────
    private final ArrayList<Long> serials = new ArrayList<>();
    private long serialCounter;
    /** Segmentos visibles de un mensaje que aún está contando (el resto espera al dibujo anterior). */
    private final java.util.Map<Long, Integer> reveal = new java.util.HashMap<>();
    private salve.sketch.SketchViewerDialog drawingViewer;
    private IllustratedReportUi illustratedReportUi;
    private final java.util.Map<String, SketchView> sketchViews = new java.util.HashMap<>();
    private final java.util.Map<String,PublicImageCard> publicImageCards=new java.util.HashMap<>();
    private final android.os.Handler publicImageHandler=new android.os.Handler(android.os.Looper.getMainLooper());

    private final class PublicImageCard extends LinearLayout {
        final ImageView picture;
        android.graphics.Bitmap bitmap;
        PublicImageCard(salve.core.research.RecentPublicVisualReference.Item item) {
            super(activity);
            setOrientation(LinearLayout.VERTICAL);
            setPadding(dp(12),dp(10),dp(12),dp(10));
            setBackgroundResource(R.drawable.salve_chat_bubble_salve);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(12),dp(4),dp(24),dp(8));setLayoutParams(lp);
            setSaveEnabled(false);
            picture=new ImageView(activity);picture.setSaveEnabled(false);picture.setAdjustViewBounds(true);
            picture.setScaleType(ImageView.ScaleType.FIT_CENTER);picture.setMaxHeight(dp(350));
            picture.setContentDescription("Imagen pública temporal: "+item.label);
            byte[] bytes=item.pixelsEncoded();
            try{
                android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();bounds.inJustDecodeBounds=true;
                android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
                if(bounds.outWidth>=64&&bounds.outHeight>=64&&bounds.outWidth<=8192&&bounds.outHeight<=8192
                   &&(long)bounds.outWidth*bounds.outHeight<=25_000_000L){
                    android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();opts.inSampleSize=1;
                    while(Math.max(bounds.outWidth,bounds.outHeight)/opts.inSampleSize>768)opts.inSampleSize*=2;
                    bitmap=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                }
            }catch(RuntimeException|OutOfMemoryError unavailable){bitmap=null;}
            if(bitmap!=null){picture.setImageBitmap(bitmap);addView(picture,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));}
            TextView credit=new TextView(activity);credit.setSaveEnabled(false);
            credit.setText((bitmap==null?"Imagen temporal no disponible":"Imagen pública temporal")+"\nFuente: "+item.pageUrl);
            credit.setTextColor(0xFFB8D3E5);credit.setTextSize(12);credit.setPadding(0,dp(6),0,0);addView(credit);
        }
        void release(){
            picture.setImageDrawable(null);
            if(bitmap!=null){bitmap.recycle();bitmap=null;}
        }
    }
    private void prunePublicImageCards(java.util.Set<String> used) {
        java.util.Iterator<java.util.Map.Entry<String,PublicImageCard>> it=publicImageCards.entrySet().iterator();
        while(it.hasNext()){
            java.util.Map.Entry<String,PublicImageCard> entry=it.next();
            if(!used.contains(entry.getKey())||salve.core.research.TransientPublicImagePreview.resolve(entry.getKey())==null){entry.getValue().release();it.remove();}
        }
    }
    private void schedulePublicImageRefresh(){
        // A separate handler owns only preview refreshes, never voice or drawing callbacks.
        publicImageHandler.removeCallbacksAndMessages(null);
        long delay=Long.MAX_VALUE;
        for(String key:publicImageCards.keySet())delay=Math.min(delay,Math.max(1,salve.core.research.TransientPublicImagePreview.remainingMillis(key)));
        if(delay!=Long.MAX_VALUE)publicImageHandler.postDelayed(()->{
            if(!activity.isFinishing()&&!activity.isDestroyed())renderMessages();
        },delay);
    }
    private final java.util.Map<String, SketchScene> scenes = new java.util.HashMap<>();
    private final java.util.Set<String> staged = new java.util.HashSet<>();
    private final ArrayList<TextView> textBlocks = new ArrayList<>();
    private boolean restoring;

    boolean sceneChatOpen() { return "chat".equals(active); }
    boolean hasTemporaryScene() { return temporaryScene!=null; }

    void closeTemporaryScene() {
        if(labImportDialog!=null){android.app.AlertDialog d=labImportDialog;labImportDialog=null;d.dismiss();}
        if(temporaryScene==null)return;
        if(temporaryScene instanceof CoverSceneCard)((CoverSceneCard)temporaryScene).close();
        if(temporaryScene instanceof ObjectLabCard)((ObjectLabCard)temporaryScene).close();
        temporaryScene=null;renderMessages();
    }

    void temporarySceneStatus(String message) {
        closeTemporaryScene();
        if(!sceneChatOpen())return;
        TextView status=new TextView(activity);status.setPadding(dp(16),dp(10),dp(16),dp(10));
        status.setTextColor(android.graphics.Color.WHITE);status.setText(message);status.setSaveEnabled(false);
        temporaryScene=status;renderMessages();scrollToEnd();
    }

    void showTemporaryScene(salve.core.scene.CoverScene.Spec spec,java.util.function.BooleanSupplier current) {
        closeTemporaryScene();if(!sceneChatOpen()||!current.getAsBoolean())return;
        temporaryScene=new CoverSceneCard(activity,spec,current,this::closeTemporaryScene);
        renderMessages();scrollToEnd();
    }

    void showTemporaryObjectLab(salve.core.scene.ObjectLab.Spec spec,java.util.function.BooleanSupplier current,boolean imported,ObjectLabCard.Planner planner) {
        closeTemporaryScene();if(!sceneChatOpen()||!current.getAsBoolean())return;
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(activity);
        long owner=identity.privateAccess()?identity.session().memoryVerificationStamp(System.currentTimeMillis()):0L;
        temporaryScene=new ObjectLabCard(activity,spec,current,imported,owner,planner,this::closeTemporaryScene);
        renderMessages();scrollToEnd();
    }

    boolean handleLiveObjectLabEars(){
        if(!sceneChatOpen()||!(temporaryScene instanceof ObjectLabCard))return false;
        ((ObjectLabCard)temporaryScene).openDirectEars();return true;
    }

    boolean handleLiveObjectLab(String text) {
        return sceneChatOpen()&&temporaryScene instanceof ObjectLabCard&&((ObjectLabCard)temporaryScene).requestNatural(text);
    }

    private void renderMessages() {
        ViewGroup thread = activity.findViewById(R.id.chatThread);
        if (textBlocks.isEmpty()) textBlocks.add(transcript);
        if (messages.isEmpty() && draft == null && temporaryScene == null) {
            prunePublicImageCards(java.util.Collections.emptySet());schedulePublicImageRefresh();
            styleBubble(transcript, true);
            transcript.setText(R.string.salve_chat_empty);
            MessageRow welcome = rowFor(transcript, true);
            welcome.show(true, null);
            if (thread.getChildCount() != 1 || thread.getChildAt(0) != welcome.root) {
                thread.removeAllViews();
                if (welcome.root.getParent() instanceof ViewGroup) ((ViewGroup) welcome.root.getParent()).removeView(welcome.root);
                thread.addView(welcome.root);
            }
            return;
        }
        java.util.List<View> desired = new ArrayList<>();
        java.util.Set<String> seenPublicImages=new java.util.HashSet<>();
        int[] textIndex = {0};
        java.util.List<String> shown = new ArrayList<>(messages);
        if (draft != null) shown.add("Salve · escribiendo\n" + draft + " ▍");
        for (int m = 0; m < shown.size(); m++) {
            boolean isDraft = m == messages.size();
            String message = shown.get(m);
            int heading = message.indexOf('\n');
            String head = heading > 0 ? message.substring(0, heading) : message;
            boolean fromSalve = head.startsWith("Salve");
            // Quién habla lo dicen el lado, el color y la cara de Salve; la burbuja lleva solo el mensaje.
            SpannableStringBuilder text = new SpannableStringBuilder();
            firstOfMessage = true;
            lastRowOfMessage = null;
            String body = heading > 0 ? message.substring(heading + 1) : "";
            long serial = isDraft ? -1 : serials.get(m);
            Integer limit = isDraft ? null : reveal.get(serial);
            // Display-only image tags are accepted only in completed Salve messages.
            java.util.List<String[]> segments=fromSalve&&!isDraft&&limit==null?
                    salve.core.research.PublicImagePreviewProtocol.segments(body):
                    SketchProtocol.segments(salve.core.research.PublicImagePreviewProtocol.literalText(body));
            int ordinal = 0;
            for (int i = 0; i < segments.size(); i++) {
                if (limit != null && i >= limit) break;
                String[] seg = segments.get(i);
                if ("text".equals(seg[0])) {
                    text.append(REGEX_1.matcher(seg[1]).replaceAll(""));
                    continue;
                }
                if("image".equals(seg[0])){
                    salve.core.research.RecentPublicVisualReference.Item item=salve.core.research.TransientPublicImagePreview.resolve(seg[1]);
                    if(item==null){text.append("[Imagen temporal ya no disponible]");continue;}
                    flushText(text,desired,textIndex,fromSalve);lastRowOfMessage=null;
                    // Repeated tags do not attach the same Android View twice.
                    if(!seenPublicImages.add(seg[1]))continue;
                    PublicImageCard card=publicImageCards.get(seg[1]);
                    if(card==null){card=new PublicImageCard(item);publicImageCards.put(seg[1],card);}
                    desired.add(card);continue;
                }
                SketchScene scene = scene(seg[1]);
                String id = isDraft ? "draft:" + seg[1] : serial + ":" + ordinal;
                ordinal++;
                if (scene == null) {
                    if (salve.sketch.TransientSketchPreview.isKey(seg[1])) {
                        sketchViews.remove(id);
                        staged.remove(id);
                        text.append("[Boceto temporal ya no disponible]");
                    }
                    continue;
                }
                flushText(text, desired, textIndex, fromSalve);
                lastRowOfMessage = null; // tras un dibujo, la hora ya no va en el bloque anterior
                SketchView view = sketchViews.get(id);
                if (view == null) {
                    view = new SketchView(activity);
                    sketchViews.put(id, view);
                    view.setOnClickListener(v -> openDrawingViewer((SketchView) v));
                    view.setOnLongClickListener(v -> confirmDrawingLab((SketchView)v));
                    view.setFocusable(true);
                    view.bind(scene, restoring, finished -> onSketchFinished(id));
                    if (!restoring && staged.add(id)) Sketches.show(scene);
                } else view.bind(scene, false, finished -> onSketchFinished(id));
                desired.add(view);
            }
            flushText(text, desired, textIndex, fromSalve);
            if (!isDraft && pdfAttachments.containsKey(serial)) {
                java.io.File remembered=pdfAttachments.get(serial);
                View existingPdfCard=pdfCards.get(serial);
                // The card itself contains only a filename/buttons. Every actual
                // preview/download/share revalidates the persistent receipt.
                java.io.File pdf=isolatedPdf(remembered)&&existingPdfCard!=null&&isolatedPdfProof()>0
                        ?remembered:privateReportPdf(remembered.getAbsolutePath());
                if (pdf != null) {
                    View card = existingPdfCard;
                    if (card == null) {
                        card = buildPdfCard(pdf);
                        pdfCards.put(serial, card);
                    }
                    desired.add(card);
                } else {
                    pdfCards.remove(serial);
                }
            }
            if (!isDraft && wordAttachments.containsKey(serial) && htmlOwnerVerified()) {
                View card = wordCards.get(serial);
                if (card == null) {
                    card = buildWordCard(wordAttachments.get(serial));
                    wordCards.put(serial, card);
                }
                desired.add(card);
            }
            if (!isDraft && excelAttachments.containsKey(serial) && htmlOwnerVerified()) {
                View card = excelCards.get(serial);
                if (card == null) {
                    card = buildExcelCard(excelAttachments.get(serial));
                    excelCards.put(serial, card);
                }
                desired.add(card);
            }
            if (!isDraft && htmlAttachments.containsKey(serial) && htmlOwnerVerified()) {
                View card = htmlCards.get(serial);
                if (card == null) {
                    card = buildHtmlCard(htmlAttachments.get(serial));
                    htmlCards.put(serial, card);
                }
                desired.add(card);
            }
            // La hora va bajo el último bloque de texto del mensaje (como en cualquier app de mensajería).
            if (lastRowOfMessage != null) {
                long when = isDraft ? 0L : m < times.size() ? times.get(m) : 0L;
                lastRowOfMessage.show(lastRowOfMessage.avatarShown, when > 0 ? timeLabel(when, fromSalve) : null);
            }
        }
        if(temporaryScene!=null)desired.add(temporaryScene);
        prunePublicImageCards(seenPublicImages);schedulePublicImageRefresh();
        // Reutiliza vistas y dibujos existentes para no reiniciar animaciones.
        int same = 0;
        while (same < desired.size() && same < thread.getChildCount()
                && thread.getChildAt(same) == desired.get(same)) same++;
        if (thread.getChildCount() > same) thread.removeViews(same, thread.getChildCount() - same);
        for (int i = same; i < desired.size(); i++) {
            View v = desired.get(i);
            if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            thread.addView(v);
        }
    }

    /** Word cards carry actual verified files, never a marker emitted by the model. */
    void showWordAttachment(salve.core.reports.WordWorkshop.Receipt receipt) {
        if (!htmlOwnerVerified()) return;
        try { salve.core.reports.WordWorkshop.verifiedFile(activity.getFilesDir(),receipt); }
        catch (java.io.IOException invalid) { appendMessage(true,"No pude comprobar el archivo Word."); return; }
        appendMessage(true,"Archivo Word local comprobado. Puedes abrirlo o compartirlo.");
        wordAttachments.put(serialCounter,receipt);
        renderMessages();
        showChat(false);
        scrollToEnd();
    }

    private View buildWordCard(salve.core.reports.WordWorkshop.Receipt receipt) {
        LinearLayout card=new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16),dp(12),dp(16),dp(12));
        card.setBackgroundResource(R.drawable.salve_chat_bubble_salve);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12),dp(4),dp(24),dp(8)); card.setLayoutParams(lp);
        TextView heading=new TextView(activity);
        heading.setText("📄 "+receipt.filename+"\n"+receipt.bytes+" bytes · SHA-256 "+receipt.sha256);
        heading.setTextColor(0xFFFFFFFF); heading.setTextSize(15); card.addView(heading);
        htmlButton(card,"Ver documento",() -> previewWord(receipt));
        htmlButton(card,"Abrir archivo",() -> wordExternal(receipt,false));
        htmlButton(card,"Compartir archivo",() -> wordExternal(receipt,true));
        return card;
    }

    private void previewWord(salve.core.reports.WordWorkshop.Receipt receipt) {
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(activity);
        long stamp=identity.session().memoryVerificationStamp(System.currentTimeMillis());
        if (!identity.privateAccess()||stamp<=0) { htmlNotice("Verifica tu identidad para abrir el archivo privado."); return; }
        try {
            TextView source=new TextView(activity);
            
            source.setTextSize(13); source.setTextIsSelectable(false); source.setSaveEnabled(false);
            // Literal text only; never load generated Word into a WebView.
            source.setText(salve.core.reports.WordWorkshop.read(activity.getFilesDir(),receipt));
            source.setPadding(dp(14),dp(12),dp(14),dp(12));
            android.widget.ScrollView scroll=new android.widget.ScrollView(activity); scroll.addView(source);
            closeWordPreview();
            if(!identity.privateAccess()||identity.session().memoryVerificationStamp(System.currentTimeMillis())!=stamp) return;
            android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(activity).setTitle(receipt.filename).setView(scroll)
                    .setPositiveButton("Cerrar",null).create();
            wordPreview=dialog;
            dialog.setOnDismissListener(d->{source.setText("");if(wordPreview==dialog)wordPreview=null;});
            dialog.show();
            wordPreviewHandler.post(new Runnable(){
                @Override public void run(){
                    if(wordPreview!=dialog)return;
                    if(!identity.privateAccess()||identity.session().memoryVerificationStamp(System.currentTimeMillis())!=stamp){closeWordPreview();return;}
                    wordPreviewHandler.postDelayed(this,200L);
                }
            });
        } catch(java.io.IOException invalid) { htmlNotice("El archivo Word no está disponible o cambió."); }
    }

    private void wordExternal(salve.core.reports.WordWorkshop.Receipt receipt,boolean share) {
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(activity);
        long stamp=identity.session().memoryVerificationStamp(System.currentTimeMillis());
        if (!identity.privateAccess()||stamp<=0) { htmlNotice("Verifica tu identidad para acceder al archivo privado."); return; }
        try {
            java.io.File file=salve.core.reports.WordWorkshop.verifiedFile(activity.getFilesDir(),receipt);
            android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(
                    activity,activity.getPackageName()+".provider",file);
            android.content.Intent intent;
            if(share) intent=new android.content.Intent(android.content.Intent.ACTION_SEND).setType(salve.core.reports.WordWorkshop.MIME)
                    .putExtra(android.content.Intent.EXTRA_STREAM,uri);
            else intent=new android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri,salve.core.reports.WordWorkshop.MIME);
            intent.setClipData(android.content.ClipData.newRawUri(receipt.filename,uri));
            intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            // Only a human tap opens Android's chooser; no automatic navigation or network use.
            if(!identity.privateAccess()||identity.session().memoryVerificationStamp(System.currentTimeMillis())!=stamp)return;
            activity.startActivity(android.content.Intent.createChooser(intent,share?"Compartir archivo Word":"Abrir archivo Word"));
        } catch(java.io.IOException|RuntimeException unavailable) { htmlNotice("No se pudo abrir o compartir el archivo Word."); }
    }

    private android.app.AlertDialog wordPreview;
    private final android.os.Handler wordPreviewHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    void closeWordPreview(){wordPreviewHandler.removeCallbacksAndMessages(null);if(wordPreview!=null)wordPreview.dismiss();wordPreview=null;}

    /** Excel cards carry actual verified files, never a marker emitted by the model. */
    void showExcelAttachment(salve.core.reports.ExcelWorkshop.Receipt receipt) {
        if (!htmlOwnerVerified()) return;
        try { salve.core.reports.ExcelWorkshop.verifiedFile(activity.getFilesDir(),receipt); }
        catch (java.io.IOException invalid) { appendMessage(true,"No pude comprobar el archivo Excel."); return; }
        appendMessage(true,"Archivo Excel local comprobado. Puedes abrirlo o compartirlo.");
        excelAttachments.put(serialCounter,receipt);
        renderMessages();
        showChat(false);
        scrollToEnd();
    }

    private View buildExcelCard(salve.core.reports.ExcelWorkshop.Receipt receipt) {
        LinearLayout card=new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16),dp(12),dp(16),dp(12));
        card.setBackgroundResource(R.drawable.salve_chat_bubble_salve);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12),dp(4),dp(24),dp(8)); card.setLayoutParams(lp);
        TextView heading=new TextView(activity);
        heading.setText("📄 "+receipt.filename+"\n"+receipt.bytes+" bytes · SHA-256 "+receipt.sha256);
        heading.setTextColor(0xFFFFFFFF); heading.setTextSize(15); card.addView(heading);
        htmlButton(card,"Ver celdas",() -> previewExcel(receipt));
        htmlButton(card,"Abrir archivo",() -> excelExternal(receipt,false));
        htmlButton(card,"Compartir archivo",() -> excelExternal(receipt,true));
        return card;
    }

    private void previewExcel(salve.core.reports.ExcelWorkshop.Receipt receipt) {
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(activity);
        long stamp=identity.session().memoryVerificationStamp(System.currentTimeMillis());
        if (!identity.privateAccess()||stamp<=0) { htmlNotice("Verifica tu identidad para abrir el archivo privado."); return; }
        try {
            TextView source=new TextView(activity);
            
            source.setTextSize(13); source.setTextIsSelectable(false); source.setSaveEnabled(false);
            // Literal text only; never load generated Excel into a WebView.
            source.setText(salve.core.reports.ExcelWorkshop.readPreview(activity.getFilesDir(),receipt));
            source.setPadding(dp(14),dp(12),dp(14),dp(12));
            android.widget.ScrollView scroll=new android.widget.ScrollView(activity); scroll.addView(source);
            closeExcelPreview();
            if(!identity.privateAccess()||identity.session().memoryVerificationStamp(System.currentTimeMillis())!=stamp) return;
            android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(activity).setTitle(receipt.filename).setView(scroll)
                    .setPositiveButton("Cerrar",null).create();
            excelPreview=dialog;
            dialog.setOnDismissListener(d->{source.setText("");if(excelPreview==dialog)excelPreview=null;});
            dialog.show();
            excelPreviewHandler.post(new Runnable(){
                @Override public void run(){
                    if(excelPreview!=dialog)return;
                    if(!identity.privateAccess()||identity.session().memoryVerificationStamp(System.currentTimeMillis())!=stamp){closeExcelPreview();return;}
                    excelPreviewHandler.postDelayed(this,200L);
                }
            });
        } catch(java.io.IOException invalid) { htmlNotice("El archivo Excel no está disponible o cambió."); }
    }

    private void excelExternal(salve.core.reports.ExcelWorkshop.Receipt receipt,boolean share) {
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(activity);
        long stamp=identity.session().memoryVerificationStamp(System.currentTimeMillis());
        if (!identity.privateAccess()||stamp<=0) { htmlNotice("Verifica tu identidad para acceder al archivo privado."); return; }
        try {
            java.io.File file=salve.core.reports.ExcelWorkshop.verifiedFile(activity.getFilesDir(),receipt);
            android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(
                    activity,activity.getPackageName()+".provider",file);
            android.content.Intent intent;
            if(share) intent=new android.content.Intent(android.content.Intent.ACTION_SEND).setType(salve.core.reports.ExcelWorkshop.MIME)
                    .putExtra(android.content.Intent.EXTRA_STREAM,uri);
            else intent=new android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri,salve.core.reports.ExcelWorkshop.MIME);
            intent.setClipData(android.content.ClipData.newRawUri(receipt.filename,uri));
            intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            // Only a human tap opens Android's chooser; no automatic navigation or network use.
            if(!identity.privateAccess()||identity.session().memoryVerificationStamp(System.currentTimeMillis())!=stamp)return;
            activity.startActivity(android.content.Intent.createChooser(intent,share?"Compartir archivo Excel":"Abrir archivo Excel"));
        } catch(java.io.IOException|RuntimeException unavailable) { htmlNotice("No se pudo abrir o compartir el archivo Excel."); }
    }

    private android.app.AlertDialog excelPreview;
    private final android.os.Handler excelPreviewHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    void closeExcelPreview(){excelPreviewHandler.removeCallbacksAndMessages(null);if(excelPreview!=null)excelPreview.dismiss();excelPreview=null;}

    /** HTML cards carry actual verified files, never a marker emitted by the model. */
    void showHtmlAttachment(salve.core.conversation.HtmlPageDraft.Receipt receipt) {
        if (!htmlOwnerVerified()) return;
        try { salve.core.conversation.HtmlPageDraft.verifiedFile(activity.getFilesDir(),receipt); }
        catch (java.io.IOException invalid) { appendMessage(true,"No pude comprobar el archivo HTML."); return; }
        appendMessage(true,"Archivo HTML local comprobado. Puedes abrirlo o compartirlo.");
        htmlAttachments.put(serialCounter,receipt);
        renderMessages();
        showChat(false);
        scrollToEnd();
    }

    private boolean htmlOwnerVerified() {
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(activity);
        return identity.privateAccess()
                && identity.session().memoryVerificationStamp(System.currentTimeMillis())>0;
    }

    private View buildHtmlCard(salve.core.conversation.HtmlPageDraft.Receipt receipt) {
        LinearLayout card=new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16),dp(12),dp(16),dp(12));
        card.setBackgroundResource(R.drawable.salve_chat_bubble_salve);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12),dp(4),dp(24),dp(8)); card.setLayoutParams(lp);
        TextView heading=new TextView(activity);
        heading.setText("📄 "+receipt.filename+"\n"+receipt.bytes+" bytes · SHA-256 "+receipt.sha256);
        heading.setTextColor(0xFFFFFFFF); heading.setTextSize(15); card.addView(heading);
        htmlButton(card,"Ver código",() -> previewHtml(receipt));
        htmlButton(card,"Abrir archivo",() -> htmlExternal(receipt,false));
        htmlButton(card,"Compartir archivo",() -> htmlExternal(receipt,true));
        return card;
    }

    private void htmlButton(LinearLayout card,String label,Runnable action) {
        TextView button=new TextView(activity);
        button.setText(label); button.setTextColor(0xFF83DFFF);
        button.setPadding(0,dp(10),0,dp(8));
        button.setOnClickListener(v -> action.run()); card.addView(button);
    }

    private void previewHtml(salve.core.conversation.HtmlPageDraft.Receipt receipt) {
        if (!htmlOwnerVerified()) { htmlNotice("Verifica tu identidad para abrir el archivo privado."); return; }
        try {
            TextView source=new TextView(activity);
            source.setTypeface(android.graphics.Typeface.MONOSPACE);
            source.setTextSize(13); source.setTextIsSelectable(true);
            // Literal text only; never load generated HTML into a WebView.
            source.setText(salve.core.conversation.HtmlPageDraft.read(activity.getFilesDir(),receipt));
            source.setPadding(dp(14),dp(12),dp(14),dp(12));
            android.widget.ScrollView scroll=new android.widget.ScrollView(activity); scroll.addView(source);
            new android.app.AlertDialog.Builder(activity).setTitle(receipt.filename).setView(scroll)
                    .setPositiveButton("Cerrar",null).show();
        } catch(java.io.IOException invalid) { htmlNotice("El archivo HTML no está disponible o cambió."); }
    }

    private void htmlExternal(salve.core.conversation.HtmlPageDraft.Receipt receipt,boolean share) {
        if (!htmlOwnerVerified()) { htmlNotice("Verifica tu identidad para acceder al archivo privado."); return; }
        try {
            java.io.File file=salve.core.conversation.HtmlPageDraft.verifiedFile(activity.getFilesDir(),receipt);
            android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(
                    activity,activity.getPackageName()+".provider",file);
            android.content.Intent intent;
            if(share) intent=new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/html")
                    .putExtra(android.content.Intent.EXTRA_STREAM,uri);
            else intent=new android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri,"text/html");
            intent.setClipData(android.content.ClipData.newRawUri(receipt.filename,uri));
            intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            // Only a human tap opens Android's chooser; no automatic navigation or network use.
            activity.startActivity(android.content.Intent.createChooser(intent,share?"Compartir archivo HTML":"Abrir archivo HTML"));
        } catch(java.io.IOException|RuntimeException unavailable) { htmlNotice("No se pudo abrir o compartir el archivo HTML."); }
    }

    private void htmlNotice(String text) {
        android.widget.Toast.makeText(activity,text,android.widget.Toast.LENGTH_LONG).show();
    }

    /** VoiceLab retains its own policy; protected report attachments require current owner proof. */
    private java.io.File privateReportPdf(String path) {
        boolean ownerVerified = salve.core.reports.SelfReport.verifiedSession(
                salve.core.identity.IdentityManager.get(activity).session(), System.currentTimeMillis());
        java.io.File regular=salve.core.reports.ReportAttachmentPolicy.resolve(activity.getFilesDir(), path, ownerVerified);
        return regular!=null?regular:salve.core.reports.ReportAttachmentPolicy.resolveIsolated(
                activity.getFilesDir(),path,this::isolatedPdfProof);
    }

    /** Private PDF attachment, shown in chat without writing to Downloads. */
    void showPdfAttachment(java.io.File pdf) {
        if (pdf == null) return;
        pdf = privateReportPdf(pdf.getAbsolutePath());
        if (pdf == null || pdfAttachments.containsValue(pdf)) return;
        appendMessage(true, "PDF listo. Puedes previsualizarlo, descargarlo o decidir compartirlo.");
        pdfAttachments.put(serialCounter, pdf);
        renderMessages();
        showChat(false);
        scrollToEnd();
    }

    private View buildPdfCard(java.io.File pdf) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setBackgroundResource(R.drawable.salve_chat_bubble_salve);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layout.setMargins(dp(12), dp(4), dp(24), dp(8));
        card.setLayoutParams(layout);
        TextView heading = new TextView(activity);
        heading.setText("📄 " + pdf.getName());
        heading.setTextColor(0xFFFFFFFF);
        heading.setTextSize(16);
        card.addView(heading);
        TextView preview = new TextView(activity);
        preview.setText("Previsualizar PDF");
        preview.setTextColor(0xFF83DFFF);
        preview.setPadding(0, dp(14), 0, dp(10));
        preview.setOnClickListener(v -> previewPdf(pdf));
        card.addView(preview);
        TextView save = new TextView(activity);
        save.setText("Descargar");
        save.setTextColor(0xFF83DFFF);
        save.setPadding(0, dp(8), 0, dp(8));
        save.setOnClickListener(v -> savePdf(pdf));
        card.addView(save);
        // Only the report library is covered by FileProvider; VoiceLab keeps local preview/download.
        if (!salve.core.reports.ReportAttachmentPolicy.voiceLab(pdf)) {
            TextView share = new TextView(activity);
            share.setText("Compartir PDF"); share.setTextColor(0xFF83DFFF); share.setPadding(0, dp(8), 0, dp(8));
            share.setOnClickListener(v -> sharePdf(pdf)); card.addView(share);
        }
        return card;
    }

    private android.app.AlertDialog isolatedPdfPreview;
    private final android.os.Handler isolatedPdfPreviewHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean isolatedPdf(java.io.File pdf) {
        return pdf!=null&&pdf.getParentFile()!=null
                &&salve.core.reports.IsolatedReportReceipt.DIRECTORY.equals(pdf.getParentFile().getName());
    }
    private long isolatedPdfProof() {
        salve.core.identity.IdentityManager identity=salve.core.identity.IdentityManager.get(activity);
        return identity.privateAccess()?identity.session().memoryVerificationStamp(System.currentTimeMillis()):0L;
    }
    void closeIsolatedPdfPreview() {
        isolatedPdfPreviewHandler.removeCallbacksAndMessages(null);
        android.app.AlertDialog previous=isolatedPdfPreview;
        isolatedPdfPreview=null;
        if(previous!=null)previous.dismiss();
    }

    private void previewPdf(java.io.File pdf) {
        if (privateReportPdf(pdf.getAbsolutePath()) == null) return;
        final boolean isolated=isolatedPdf(pdf);
        final long proof=isolated?isolatedPdfProof():0L;
        if(isolated&&proof<=0)return;
        if(isolated)closeIsolatedPdfPreview();
        try {
            android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(
                    pdf, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
            android.graphics.pdf.PdfRenderer renderer = new android.graphics.pdf.PdfRenderer(fd);
            final int[] index = {0};
            android.widget.ImageView image = new android.widget.ImageView(activity);
            image.setAdjustViewBounds(true);
            image.setBackgroundColor(0xFFFFFFFF);
            Runnable render = () -> {
                try (android.graphics.pdf.PdfRenderer.Page page = renderer.openPage(index[0])) {
                    android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(
                            page.getWidth() * 2, page.getHeight() * 2, android.graphics.Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(android.graphics.Color.WHITE);
                    page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    image.setImageBitmap(bitmap);
                }
            };
            render.run();
            if(isolated&&isolatedPdfProof()!=proof) {
                image.setImageDrawable(null);renderer.close();fd.close();return;
            }
            android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity)
                    .setTitle(isolated?"PDF · datos aportados":"Informe VoiceLab")
                    .setView(image)
                    .setNegativeButton("Cerrar", (d, w) -> {})
                    .setNeutralButton("Guardar", (d, w) -> {if(!isolated||isolatedPdfProof()==proof)savePdf(pdf);})
                    .setPositiveButton("Siguiente", null)
                    .create();
            dialog.setOnShowListener(d -> dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {
                        if(isolated&&(isolatedPdfProof()!=proof||privateReportPdf(pdf.getAbsolutePath())==null)){
                            closeIsolatedPdfPreview();return;
                        }
                        index[0] = (index[0] + 1) % renderer.getPageCount();
                        render.run();
                    }));
            dialog.setOnDismissListener(d -> {
                if(isolated) {
                    image.setImageDrawable(null);
                    if(isolatedPdfPreview==dialog) {
                        isolatedPdfPreview=null;isolatedPdfPreviewHandler.removeCallbacksAndMessages(null);
                    }
                }
                try { renderer.close(); } catch (Exception ignored) {}
                try { fd.close(); } catch (Exception ignored) {}
            });
            if(isolated)isolatedPdfPreview=dialog;
            dialog.show();
            if(isolated)isolatedPdfPreviewHandler.post(new Runnable() {
                @Override public void run() {
                    if(isolatedPdfPreview!=dialog)return;
                    if(activity.isFinishing()||activity.isDestroyed()||isolatedPdfProof()!=proof) {
                        closeIsolatedPdfPreview();return;
                    }
                    isolatedPdfPreviewHandler.postDelayed(this,200L);
                }
            });
        } catch (Exception e) {
            android.widget.Toast.makeText(activity, "No se pudo abrir la vista previa", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void sharePdf(java.io.File pdf) {
        final boolean isolated=isolatedPdf(pdf);
        final long proof=isolated?isolatedPdfProof():0L;
        if(isolated&&proof<=0)return;
        java.io.File verified=privateReportPdf(pdf.getAbsolutePath());
        if(verified==null||(isolated&&isolatedPdfProof()!=proof))return;
        try {
            android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(activity, activity.getPackageName()+".provider",verified);
            android.content.Intent send=new android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/pdf")
                    .putExtra(android.content.Intent.EXTRA_STREAM,uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(isolated&&isolatedPdfProof()!=proof)return;
            activity.startActivity(android.content.Intent.createChooser(send,"Compartir PDF"));
        } catch(RuntimeException failure) {
            android.widget.Toast.makeText(activity,"No se pudo compartir el PDF",android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void savePdf(java.io.File pdf) {
        if (privateReportPdf(pdf.getAbsolutePath()) == null || android.os.Build.VERSION.SDK_INT < 29) return;
        final boolean isolated=isolatedPdf(pdf);
        final long proof=isolated?isolatedPdfProof():0L;
        if(isolated&&proof<=0)return;
        android.net.Uri uri = null;
        try {
            android.content.ContentValues values = new android.content.ContentValues();
            values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                    pdf.getName());
            values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
            values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_DOWNLOADS + "/Salve");
            if(isolated)values.put(android.provider.MediaStore.MediaColumns.IS_PENDING,1);
            uri = activity.getContentResolver().insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new java.io.IOException("No destination");
            try (java.io.InputStream in = new java.io.FileInputStream(pdf);
                 java.io.OutputStream out = activity.getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new java.io.IOException("No output");
                byte[] buffer = new byte[8192]; int n;
                while ((n = in.read(buffer)) != -1) {
                    if(isolated&&isolatedPdfProof()!=proof)throw new java.io.IOException("Owner changed");
                    out.write(buffer,0,n);
                }
            }
            if(isolated) {
                if(isolatedPdfProof()!=proof||privateReportPdf(pdf.getAbsolutePath())==null)
                    throw new java.io.IOException("Owner or PDF changed");
                android.content.ContentValues ready=new android.content.ContentValues();
                ready.put(android.provider.MediaStore.MediaColumns.IS_PENDING,0);
                if(activity.getContentResolver().update(uri,ready,null,null)<=0)throw new java.io.IOException("No published export");
            }
            android.widget.Toast.makeText(activity, "Guardado en Descargas/Salve", android.widget.Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            if (uri != null) activity.getContentResolver().delete(uri, null, null);
            android.widget.Toast.makeText(activity, "No se pudo guardar el PDF", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private int dp(float n) { return Math.round(n * activity.getResources().getDisplayMetrics().density); }

    private void styleBubble(TextView block, boolean fromSalve) {
        // Evita recrear el fondo/medidas en cada token del texto progresivo.
        if (Boolean.valueOf(fromSalve).equals(block.getTag())) return;
        block.setTag(Boolean.valueOf(fromSalve));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.gravity = fromSalve ? Gravity.START : Gravity.END;
        params.setMargins(dp(2), dp(6), dp(2), dp(4));
        block.setLayoutParams(params);
        block.setMaxWidth(Math.max(dp(200), activity.getResources().getDisplayMetrics().widthPixels - dp(fromSalve ? 120 : 96)));
        block.setBackgroundResource(fromSalve ? R.drawable.salve_chat_bubble_salve : R.drawable.salve_chat_bubble_user);
        block.setTextColor(fromSalve ? 0xFFE8F2F6 : 0xFFFFFFFF);
        block.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17);
        block.setPadding(dp(18), dp(14), dp(18), dp(14));
        block.setTextIsSelectable(true);
    }

    private void flushText(SpannableStringBuilder text, java.util.List<View> desired,
                           int[] index, boolean fromSalve) {
        if (text.length() == 0) return;
        TextView block;
        if (index[0] < textBlocks.size()) block = textBlocks.get(index[0]);
        else {
            block = new TextView(activity);
            block.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, transcript.getTextSize());
            block.setLineSpacing(transcript.getLineSpacingExtra(), transcript.getLineSpacingMultiplier());
            textBlocks.add(block);
        }
        styleBubble(block, fromSalve);
        index[0]++;
        CharSequence value = new SpannableStringBuilder(text);
        if (!value.toString().equals(block.getText().toString())) block.setText(value);
        MessageRow row = rowFor(block, fromSalve);
        row.show(fromSalve && firstOfMessage, null);
        firstOfMessage = false;
        lastRowOfMessage = row;
        desired.add(row.root);
        text.clear();
        text.clearSpans();
    }

    // ───────── filas de mensaje: cara de Salve, burbuja y hora ─────────
    private boolean firstOfMessage;
    private MessageRow lastRowOfMessage;
    private final java.util.Map<TextView, MessageRow> rows = new java.util.IdentityHashMap<>();

    /** Una fila del chat: [cara de Salve] [burbuja + hora] a la izquierda, o [burbuja + hora ✓✓] a la derecha. */
    private final class MessageRow {
        final LinearLayout root, column;
        final ImageView avatar;
        final TextView time;
        boolean fromSalve, avatarShown;

        MessageRow(TextView bubble) {
            root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            avatar = new ImageView(activity);
            avatar.setImageResource(R.drawable.salve_chat_avatar);
            avatar.setContentDescription("Salve");
            LinearLayout.LayoutParams face = new LinearLayout.LayoutParams(dp(42), dp(42));
            face.setMargins(0, dp(8), dp(8), 0);
            avatar.setLayoutParams(face);
            column = new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            time = new TextView(activity);
            time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            time.setTextColor(0xFF8FA6B5);
            time.setVisibility(View.GONE);
            if (bubble.getParent() instanceof ViewGroup) ((ViewGroup) bubble.getParent()).removeView(bubble);
            column.addView(bubble);
            column.addView(time);
            root.addView(avatar);
            root.addView(column);
        }

        void bind(boolean salve) {
            fromSalve = salve;
            avatar.setVisibility(salve ? View.INVISIBLE : View.GONE);
            column.setGravity(salve ? Gravity.START : Gravity.END);
            root.setPadding(salve ? 0 : dp(48), 0, salve ? dp(24) : 0, 0);
            LinearLayout.LayoutParams t = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            t.gravity = salve ? Gravity.START : Gravity.END;
            t.setMargins(salve ? dp(14) : 0, 0, salve ? 0 : dp(10), dp(6));
            time.setLayoutParams(t);
        }

        /** @param face cara de Salve visible (primer bloque de su mensaje); @param stamp hora, o null para ocultarla. */
        void show(boolean face, CharSequence stamp) {
            avatarShown = face;
            if (fromSalve) avatar.setVisibility(face ? View.VISIBLE : View.INVISIBLE);
            if (stamp == null) time.setVisibility(View.GONE);
            else { time.setText(stamp); time.setVisibility(View.VISIBLE); }
        }
    }

    private MessageRow rowFor(TextView bubble, boolean fromSalve) {
        MessageRow row = rows.get(bubble);
        if (row == null) { row = new MessageRow(bubble); rows.put(bubble, row); row.bind(fromSalve); }
        else if (row.fromSalve != fromSalve) row.bind(fromSalve);
        return row;
    }

    /** «4:03 p. m.» según el formato del teléfono; los mensajes de Bryan llevan ✓✓ como enviados. */
    private CharSequence timeLabel(long when, boolean fromSalve) {
        String clock = android.text.format.DateFormat.getTimeFormat(activity).format(new java.util.Date(when));
        if (fromSalve) return clock;
        SpannableStringBuilder label = new SpannableStringBuilder(clock).append("  ✓✓");
        label.setSpan(new ForegroundColorSpan(0xFF6ED6FF), clock.length() + 2, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setSpan(new StyleSpan(Typeface.BOLD), clock.length() + 2, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return label;
    }

    /** The user must deliberately select a visible drawing and approve this detached copy. */
    private boolean confirmDrawingLab(SketchView view) {
        if(!(activity instanceof MainActivity)||!sceneChatOpen())return false;
        final long proof=isolatedPdfProof();
        final SketchScene selected=view.scene();
        if(proof<=0||selected==null||selected.isSelfPortrait()){
            android.widget.Toast.makeText(activity,"Verifica tu sesión y selecciona un dibujo distinto del avatar.",android.widget.Toast.LENGTH_SHORT).show();return true;
        }
        if(labImportDialog!=null)labImportDialog.dismiss();
        android.app.AlertDialog opened=new android.app.AlertDialog.Builder(activity).setTitle("Usar dibujo en el laboratorio")
            .setMessage("Se copiarán temporalmente los trazos de este dibujo; no se modificarán ni se guardarán los originales.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Usar copia",(dialog,which)->{
                if(isolatedPdfProof()!=proof||!sceneChatOpen()||!view.isAttachedToWindow()||view.scene()!=selected)return;
                if(selected.isObservedPreview()&&salve.sketch.TransientSketchPreview.resolve(selected.key)!=selected)return;
                ((MainActivity)activity).startImportedObjectLab(selected,proof);
            }).create();
        labImportDialog=opened;opened.setOnDismissListener(d->{if(labImportDialog==opened)labImportDialog=null;});opened.show();
        return true;
    }

    private void openDrawingViewer(SketchView view) {
        SketchScene selected = view.scene();
        if (selected == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (selected.isObservedPreview() && salve.sketch.TransientSketchPreview.resolve(selected.key) == null) {
            android.widget.Toast.makeText(activity, "El boceto temporal ya no está disponible", android.widget.Toast.LENGTH_SHORT).show();
            renderMessages();
            return;
        }
        if (drawingViewer != null) drawingViewer.dismiss();
        final long reportProof=isolatedPdfProof();
        Runnable reportAction=reportProof<=0?null:()->{
            if(isolatedPdfProof()!=reportProof){
                android.widget.Toast.makeText(activity,"La verificación cambió; abre de nuevo el dibujo.",android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            if(illustratedReportUi==null)illustratedReportUi=new IllustratedReportUi(activity,this::isolatedPdfProof,receipt->showPdfAttachment(receipt.file));
            illustratedReportUi.start(selected,reportProof);
        };
        drawingViewer = new salve.sketch.SketchViewerDialog(activity, selected,reportAction);
        final salve.sketch.SketchViewerDialog opened = drawingViewer;
        opened.setOnDismissListener(dialog -> { if (drawingViewer == opened) drawingViewer = null; });
        opened.show();
        if (!opened.isShowing() && drawingViewer == opened) drawingViewer = null;
    }

    private int sketchVersion = -1;

    private SketchScene scene(String key) {
        if (salve.sketch.TransientSketchPreview.isKey(key)) return salve.sketch.TransientSketchPreview.resolve(key);
        if (sketchVersion != Sketches.version()) { scenes.clear(); sketchVersion = Sketches.version(); }
        SketchScene cached = scenes.get(key);
        if (cached != null) return cached;
        SketchLibrary library = Sketches.loaded();
        SketchScene made = library == null ? null : SketchScene.fromKey(library, key);
        if (made != null) scenes.put(key, made);
        return made;
    }

    /** Terminado un dibujo, el relato sigue hasta el siguiente. */
    private void onSketchFinished(String id) {
        int colon = id.indexOf(':');
        if (colon <= 0 || id.startsWith("draft:")) return;
        long serial;
        try { serial = Long.parseLong(id.substring(0, colon)); } catch (NumberFormatException e) { return; }
        Integer limit = reveal.get(serial);
        int index = serials.indexOf(serial);
        if (limit == null || index < 0) return;
        String message = messages.get(index);
        java.util.List<String[]> segments = SketchProtocol.segments(message.substring(message.indexOf('\n') + 1));
        int next = -1;
        for (int i = limit; i < segments.size(); i++) if ("sketch".equals(segments.get(i)[0])) { next = i + 1; break; }
        if (next < 0 || next >= segments.size()) reveal.remove(serial);
        else { reveal.put(serial, next); paceTimeout(serial, next); }
        renderMessages();
        scrollToEnd();
    }

    /** Si nadie mira el chat (o el dibujo queda fuera de pantalla), el relato no se queda esperando. */
    private void paceTimeout(long serial, int limit) {
        chat.postDelayed(() -> {
            Integer current = reveal.get(serial);
            if (current == null || current != limit) return;
            int index = serials.indexOf(serial);
            if (index < 0) return;
            String message = messages.get(index);
            java.util.List<String[]> segments = SketchProtocol.segments(message.substring(message.indexOf('\n') + 1));
            int ordinal = -1;
            for (int i = 0; i < limit && i < segments.size(); i++) if ("sketch".equals(segments.get(i)[0])) ordinal++;
            onSketchFinished(serial + ":" + Math.max(0, ordinal));
        }, 9500);
    }

    private static String plain(String text) {
        return REGEX_2.matcher(salve.core.research.PublicImagePreviewProtocol.strip(text)).replaceAll(" ").trim();
    }

    private void scrollToEnd() { scroll.post(() -> scroll.smoothScrollTo(0, scroll.getChildAt(0).getHeight())); }

    void save(Bundle state) {
        ArrayList<String> persistable=new ArrayList<>(messages.size());
        for(String message:messages)persistable.add(salve.core.research.PublicImagePreviewProtocol.strip(message));
        state.putStringArrayList("stage_messages",persistable);
        long[] stamps = new long[times.size()];
        for (int i = 0; i < stamps.length; i++) stamps[i] = times.get(i);
        state.putLongArray("stage_times", stamps);
        ArrayList<String> pdfPaths = new ArrayList<>(serials.size());
        for (long id : serials) {
            java.io.File pdf = pdfAttachments.get(id);
            pdfPaths.add(pdf != null && pdf.isFile() ? pdf.getAbsolutePath() : "");
        }
        state.putStringArrayList("stage_pdf_paths", pdfPaths);
        ArrayList<String> wordReceipts = new ArrayList<>(serials.size());
        for (long id : serials) {
            salve.core.reports.WordWorkshop.Receipt receipt = wordAttachments.get(id);
            wordReceipts.add(receipt==null?"":receipt.filename+"|"+receipt.sha256+"|"+receipt.bytes);
        }
        state.putStringArrayList("stage_word_receipts",wordReceipts);
        ArrayList<String> excelReceipts = new ArrayList<>(serials.size());
        for (long id : serials) {
            salve.core.reports.ExcelWorkshop.Receipt receipt = excelAttachments.get(id);
            excelReceipts.add(receipt==null?"":receipt.filename+"|"+receipt.sha256+"|"+receipt.bytes);
        }
        state.putStringArrayList("stage_excel_receipts",excelReceipts);
        ArrayList<String> htmlReceipts = new ArrayList<>(serials.size());
        for (long id : serials) {
            salve.core.conversation.HtmlPageDraft.Receipt receipt = htmlAttachments.get(id);
            htmlReceipts.add(receipt==null?"":receipt.filename+"|"+receipt.sha256+"|"+receipt.bytes);
        }
        state.putStringArrayList("stage_html_receipts",htmlReceipts);
        state.putCharSequence("stage_caption", caption.getText());
        state.putString("stage_panel", active);
        state.putBoolean("stage_chat_expanded", chatFullScreen);
    }
}
