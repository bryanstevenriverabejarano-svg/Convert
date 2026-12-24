package salve.presentation.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import salve.core.GestorAjedrez;
import salve.core.chess.ChessGame;
import salve.core.chess.ChessExperience;
import salve.sketch.SketchAnimation;
import salve.sketch.SketchPainter;
import salve.sketch.SketchScene;

/** Private, offline-first chess game. The Fourier grid is visual; only ChessGame decides legality. */
public final class ChessActivity extends Activity {
    private static final int BACK = 0xff081322, LIGHT = 0xff427181, DARK = 0xff183c54;
    private static final int SELECTED = 0xffaa793c, TARGET = 0xff347962, INK = 0xffe6faff;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private GestorAjedrez chess;
    private PrivateActivitySession access;
    private boolean allowed(){return access!=null&&access.current();}
    private ChessGame game;
    private final TextView[] squares = new TextView[64];
    private TextView status, log, learning;
    private EditText notation;
    private Button submit, reset, backup, restore, resetLearning, episodes, history;
    private boolean busy, closed;
    private int selected = -1;
    private List<String> legal = new ArrayList<>();

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        access=new PrivateActivitySession(this);
        if(!allowed())return;
        chess = new GestorAjedrez(this,this::allowed);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(12), dp(12), dp(12), dp(16));
        page.setBackgroundColor(BACK); scroll.addView(page);
        TextView title = label("Ajedrez con Salve", 24);
        title.setGravity(Gravity.CENTER); page.addView(title);
        TextView subtitle = label("Tablero astral · Tú: blancas · Salve: negras", 14);
        subtitle.setGravity(Gravity.CENTER); page.addView(subtitle);
        status = label("Recuperando nuestra partida…", 16); page.addView(status);
        FrameLayout board = new BoardFrame(this);
        LinearLayout rows = new LinearLayout(this); rows.setOrientation(LinearLayout.VERTICAL);
        board.addView(rows, new FrameLayout.LayoutParams(-1, -1));
        for (int r = 7; r >= 0; r--) {
            LinearLayout row = new LinearLayout(this);
            rows.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
            for (int c = 0; c < 8; c++) {
                int square = r * 8 + c;
                TextView cell = label("", 27);
                cell.setGravity(Gravity.CENTER); cell.setSingleLine(true);
                cell.setOnClickListener(v -> choose(square));
                squares[square] = cell;
                row.addView(cell, new LinearLayout.LayoutParams(0, -1, 1));
            }
        }
        board.addView(new FourierGrid(this), new FrameLayout.LayoutParams(-1, -1));
        page.addView(board, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout files = new LinearLayout(this);
        for (char file = 'a'; file <= 'h'; file++) {
            TextView mark = label(String.valueOf(file), 12); mark.setGravity(Gravity.CENTER);
            files.addView(mark, new LinearLayout.LayoutParams(0, -2, 1));
        }
        page.addView(files);
        page.addView(label("Toca una pieza blanca y una casilla verde. También puedes escribir e2e4.", 14));
        notation = new EditText(this);
        notation.setSingleLine(true); notation.setTextColor(INK); notation.setHintTextColor(0xffa3bfcd);
        notation.setHint("Jugada · e2e4"); notation.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        notation.setSaveEnabled(false);notation.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);notation.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        notation.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(12)});
        page.addView(notation);
        submit = button(page, "Jugar"); submit.setOnClickListener(v -> {
            if (game != null && !game.whiteToMove()) runBlack();
            else play(notation.getText().toString());
        });
        log = label("", 14); page.addView(log);
        learning = label("", 13); page.addView(learning);
        resetLearning = button(page, "Reiniciar aprendizaje");
        resetLearning.setOnClickListener(v -> confirm("Reiniciar aprendizaje", "¿Reiniciar los pesos y desactivar el uso de partidas anteriores? Se conservan el tablero y el historial.", () -> {
            ChessGame current = game;
            perform(() -> {
                if (!chess.resetLearning(current)) throw new IllegalStateException("No se pudo reiniciar el aprendizaje.");
                return current;
            }, "Pesos locales reiniciados y uso de partidas anteriores desactivado; archivo conservado.");
        }));
        episodes = button(page, "");
        episodes.setOnClickListener(v -> {
            boolean enabled = !chess.episodesEnabled();
            ChessGame current = game;
            perform(() -> {
                if (!chess.setEpisodesEnabled(enabled))
                    throw new IllegalStateException("No pude confirmar el cambio del uso de partidas.");
                return current;
            }, enabled ? "Uso de partidas anteriores activado localmente." : "Uso de partidas anteriores desactivado; el historial se conserva.");
        });
        history = button(page, "Historial de partidas");
        history.setOnClickListener(v -> showHistory());
        reset = button(page, "Nueva partida");
        reset.setOnClickListener(v -> confirm("Nueva partida", "¿Reemplazar la partida guardada en este móvil?", () -> {
            ChessGame expected = game;
            perform(() -> {
                ChessGame next = ChessGame.start();
                if (!chess.save(expected, next)) throw new IllegalStateException("No se pudo guardar la nueva partida.");
                return next;
            }, "Nueva partida guardada.");
        }));
        backup = button(page, "Guardar copia en pCloud");
        backup.setOnClickListener(v -> confirm("Guardar partida", "¿Reemplazar la copia de ajedrez que tienes en pCloud?", () -> {
            ChessGame current = game;
            perform(() -> {
                if (!chess.backup(current)) throw new IllegalStateException("No se pudo guardar la copia en pCloud.");
                return current;
            }, "Copia de partida guardada en pCloud.");
        }));
        if (!chess.cloudReady()) page.addView(label("pCloud no está activo; la partida local funciona sin conexión.", 13));
        restore = button(page, "Recuperar copia de pCloud");
        restore.setOnClickListener(v -> confirm("Recuperar partida", "¿Reemplazar la partida local por la copia guardada en pCloud?", () -> {
            ChessGame expected = game;
            perform(() -> {
                ChessGame next = chess.readBackup();
                if (!chess.save(expected, next)) throw new IllegalStateException("No se pudo guardar la copia recuperada.");
                return next;
            }, "Partida recuperada.");
        }));
        button(page, "Volver a Salve").setOnClickListener(v -> finish());
        setContentView(scroll);
        perform(chess::load, "");
    }

    private void showHistory() {
        if (busy || !allowed()) return;
        try {
            List<ChessExperience.Receipt> records = chess.historyEntries();
            if (records.isEmpty()) {
                access.show(new AlertDialog.Builder(this).setTitle("Historial").setMessage("Las partidas terminadas o reemplazadas se guardarán aquí.").setPositiveButton("Cerrar",null).create());
                return;
            }
            java.util.Collections.reverse(records);
            String[] labels = new String[records.size()];
            java.text.DateFormat time = java.text.DateFormat.getDateTimeInstance();
            for(int i=0;i<records.size();i++) {
                ChessExperience.Receipt r=records.get(i);
                labels[i]=time.format(new java.util.Date(r.at)) + " · " + r.id.substring(0,8);
            }
            access.show(new AlertDialog.Builder(this).setTitle("Partidas archivadas").setItems(labels,(d,i)-> {
                if(!allowed())return;
                ChessExperience.Receipt r=records.get(i);
                access.show(new AlertDialog.Builder(this).setTitle(labels[i])
                        .setMessage(r.saved.substring("SALVE-CHESS-1\n".length()) + "\n\nExperiencia registrada desde la media jugada "+(r.firstPly+1))
                        .setPositiveButton("Cerrar",null).create());
            }).setNegativeButton("Cerrar",null).create());
        } catch(RuntimeException denied) {
            access.show(new AlertDialog.Builder(this).setTitle("Historial").setMessage("Verifícate en Salve o revisa el estado del archivo de partidas.").setPositiveButton("Cerrar",null).create());
        }
    }

    private void confirm(String title, String message, Runnable task) {
        if (busy || !allowed()) return;
        access.show(new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setNegativeButton("Cancelar", null).setPositiveButton("Confirmar", (d, w) -> {if(allowed())task.run();}).create());
    }
    private void choose(int square) {
        if (!allowed() || busy || game == null || !game.whiteToMove() || !game.result().isEmpty()) return;
        if (Character.isUpperCase(game.piece(square))) { selected = square == selected ? -1 : square; render(""); return; }
        if (selected < 0) return;
        String prefix = ChessGame.name(selected) + ChessGame.name(square);
        List<String> options = new ArrayList<>();
        for (String m : legal) if (m.startsWith(prefix)) options.add(m);
        if (options.isEmpty()) { render("Jugada ilegal. El tablero no ha cambiado."); return; }
        if (options.size() == 1) { play(options.get(0)); return; }
        // Every promotion choice is explicit; never silently replace the pawn.
        String[] names = {"Dama", "Torre", "Alfil", "Caballo"};
        String[] moves = {prefix + "q", prefix + "r", prefix + "b", prefix + "n"};
        access.show(new AlertDialog.Builder(this).setTitle("Corona tu peón").setItems(names, (d, i) -> play(moves[i])).create());
    }
    private void play(String move) {
        if (busy || game == null || !game.whiteToMove()) return;
        ChessGame current = game;
        perform(() -> chess.playTurn(current, move), "");
    }
    private void runBlack() {
        if (busy || game == null || game.whiteToMove()) return;
        ChessGame current = game;
        perform(() -> chess.playTurn(current, null), "");
    }

    private interface Work { ChessGame run() throws Exception; }
    private void perform(Work work, String success) {
        if (busy || closed || !allowed()) return;
        busy = true; render("Un momento…");
        io.execute(() -> {
            ChessGame next = null; String message = success;
            try { access.require();next = work.run();access.require(); }
            catch (Exception failed) {
                if (failed instanceof IllegalArgumentException || failed instanceof IllegalStateException)
                    message = failed.getMessage();
                else message = "No pude completar la operación. La partida local se conserva.";
            }
            ChessGame result = next; String notice = message;
            runOnUiThread(() -> {
                if (closed || !allowed()) return;
                busy = false;
                if (result != null) { game = result; selected = -1; notation.setText(""); }
                render(notice == null ? "" : notice);
            });
        });
    }
    private void render(String notice) {
        if(!allowed())return;
        boolean playable = game != null && game.result().isEmpty();
        legal = playable ? game.legalMoves() : new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            char p = game == null ? '.' : game.piece(i);
            boolean dark = (i / 8 + i % 8) % 2 == 0;
            boolean destination = false;
            if (selected >= 0) {
                String prefix = ChessGame.name(selected) + ChessGame.name(i);
                for (String m : legal) if (m.startsWith(prefix)) destination = true;
            }
            TextView cell = squares[i];
            cell.setBackgroundColor(i == selected ? SELECTED : destination ? TARGET : dark ? DARK : LIGHT);
            cell.setText(glyph(p));
            cell.setTextColor(Character.isLowerCase(p) ? 0xff081018 : Color.WHITE);
            cell.setShadowLayer(dp(1), 0, dp(1), Character.isLowerCase(p) ? INK : BACK);
            cell.setContentDescription(ChessGame.name(i) + ", " + pieceName(p)
                    + (destination ? ", jugada válida" : ""));
            cell.setEnabled(!busy && playable && game.whiteToMove());
        }
        String state = game == null ? "No hay una partida legible. Puedes crear una o recuperar una copia." :
                !playable ? game.result() : (game.whiteToMove() ? "Tu turno" : "Turno de Salve")
                        + (game.inCheck(game.whiteToMove()) ? " · Jaque" : "");
        status.setText(notice.isEmpty() ? state : notice + "\n" + state);
        List<String> moves = game == null ? java.util.Collections.emptyList() : game.history();
        int n = moves.size();
        String last = n == 0 ? "" : "Últimas jugadas: " + String.join(" · ", moves.subList(Math.max(0, n - 6), n));
        log.setText(last + (n == 0 ? "" : "\n") + "Movimientos registrados: " + n);
        submit.setText(game != null && !game.whiteToMove() ? "Turno de Salve" : "Jugar");
        submit.setEnabled(!busy && playable); notation.setEnabled(!busy && playable && game.whiteToMove());
        String recall=chess.recallSummary();
        learning.setText(chess.learningSummary() + (recall.isEmpty() ? "" : "\n" + recall));
        episodes.setText(chess.episodesEnabled() ? "Desactivar recuerdos de partidas" : "Activar recuerdos de partidas");
        episodes.setEnabled(!busy); history.setEnabled(!busy);
        resetLearning.setEnabled(!busy && game != null);
        reset.setEnabled(!busy); backup.setEnabled(!busy && game != null && chess.cloudReady());
        restore.setEnabled(!busy && chess.cloudReady());
    }
    private TextView label(String t, int sp) {
        TextView view = new TextView(this); view.setText(t); view.setTextSize(sp); view.setTextColor(INK);
        view.setPadding(dp(2), dp(5), dp(2), dp(5)); return view;
    }
    private Button button(LinearLayout page, String title) {
        Button b = new Button(this); b.setText(title); b.setAllCaps(false); page.addView(b); return b;
    }
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private static String glyph(char p) {
        switch (p) {
            case 'K': return "♔"; case 'Q': return "♕"; case 'R': return "♖"; case 'B': return "♗"; case 'N': return "♘"; case 'P': return "♙";
            case 'k': return "♚"; case 'q': return "♛"; case 'r': return "♜"; case 'b': return "♝"; case 'n': return "♞"; case 'p': return "♟";
            default: return "";
        }
    }
    private static String pieceName(char p) {
        String name;
        switch (Character.toLowerCase(p)) {
            case 'k': name="rey"; break; case 'q': name="dama"; break; case 'r': name="torre"; break;
            case 'b': name="alfil"; break; case 'n': name="caballo"; break; case 'p': name="peón"; break; default: return "vacía";
        }
        return name + (Character.isUpperCase(p) ? " blanco" : " negro");
    }
    @Override protected void onPause(){closed=true;if(access!=null)access.close();io.shutdownNow();finish();super.onPause();}
    @Override protected void onDestroy() { closed = true;if(access!=null)access.close();io.shutdownNow(); super.onDestroy(); }

    private static final class BoardFrame extends FrameLayout {
        BoardFrame(Context c) { super(c); }
        @Override protected void onMeasure(int w, int h) {
            int side = MeasureSpec.getSize(w);
            super.onMeasure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY));
        }
    }
    /** The grid is a genuine Fourier drawing using the same painter as Salve's other sketches. */
    private static final class FourierGrid extends View {
        private final SketchAnimation animation = new SketchAnimation(SketchScene.chessGrid());
        private final SketchPainter painter;
        private final RectF bounds = new RectF();
        private final long started = SystemClock.uptimeMillis();
        FourierGrid(Context c) {
            super(c); painter = new SketchPainter(c.getResources().getDisplayMetrics().density * .6f);
            setClickable(false); setFocusable(false); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas canvas) {
            bounds.set(0, 0, getWidth(), getHeight());
            boolean animate = android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled();
            float elapsed = animate ? (SystemClock.uptimeMillis() - started) * animation.duration() / 4000f : animation.duration();
            painter.draw(canvas, animation, Math.min(elapsed, animation.duration()), bounds, .75f, true);
            if (elapsed < animation.duration()) postInvalidateOnAnimation();
        }
    }
}
