package salve.presentation.ui;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import android.annotation.SuppressLint;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.salve.app.R;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import salve.core.DiarioSecreto;
import salve.core.GrafoRecuerdos;
import salve.core.MemoriaEmocional;
import salve.core.ModelConsoleOverlay;
import salve.core.ModelCatalog;
import salve.core.ModelStore;
import salve.core.MotorConversacional;
import salve.core.SalveLLM;
import salve.core.GeminiService;
import salve.core.ModelResult;
import salve.core.PdfGenerator;
import salve.core.ReconocimientoFacial;
import salve.core.ThinkWorker;
import salve.data.sync.CloudSyncManager;
import salve.data.sync.PCloudOAuth;
import salve.data.sync.SyncWorker;
import salve.services.VideoAnalysisManager;
import salve.presentation.viewmodel.ModelDownloadViewModel;
import salve.core.text.FastText;

public class MainActivity extends AppCompatActivity {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("[^a-z0-9ñü\\s]");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile(".*\\bgestionas?\\b.*");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile(".*/");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("[ \\t\\x0B\\f\\r]+");
    private static final java.util.regex.Pattern REGEX_7 = java.util.regex.Pattern.compile("([!?¡¿,.])\\1{2,}");
    private static final java.util.regex.Pattern REGEX_8 = java.util.regex.Pattern.compile("\\b(\\p{L}{2,30})\\b(?:\\s+\\1\\b){3,}");
    private static final java.util.regex.Pattern REGEX_9 = java.util.regex.Pattern.compile("(\\b\\p{L}{2,30}\\b\\s+\\b\\p{L}{2,30}\\b)(?:\\s+\\1){2,}");
    private static final java.util.regex.Pattern REGEX_10 = java.util.regex.Pattern.compile("(\\b\\p{L}{2,30}\\b\\s+\\b\\p{L}{2,30}\\b\\s+\\b\\p{L}{2,30}\\b)(?:\\s+\\1){2,}");

    // Expresiones fijas compiladas una sola vez (antes se recompilaban en cada llamada).
    private static final java.util.regex.Pattern PCLOUD_ACTIVE_PATTERN =
            java.util.regex.Pattern.compile("(?<!\\p{L})activo");


    private final java.util.concurrent.ExecutorService inferenceChecks =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final ActivityResultLauncher<Intent> plansLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null || this.motorConversacional == null) return;
                String id = result.getData().getStringExtra(AgentPlansActivity.EXTRA_PLAN_ID);
                if (id == null || !REGEX_1.matcher(id).matches()) return;
                this.stageController.showChat(false);
                procesarMensajeUsuario("resultado plan " + id, false);
            });
    private PCloudOAuth pCloudOAuth;
    private String visualQuestion;
    private boolean visualLocalOnly;
    private salve.core.visual.VisualMemoryRecord photoInChat;
    private android.widget.ImageView photoContextPreview;
    private TextView photoContextLabel;
    private View photoContextPanel;
    private final ActivityResultLauncher<String[]> localModelPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) importarModeloLocal(uri);
            });
    /** Un documento (PDF o texto) para que Salve lo lea: después se elige qué hacer con él. */
    private final ActivityResultLauncher<String[]> documentPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                prepararLectura(uri, getContentResolver().getType(uri));
            });

    private final ActivityResultLauncher<String[]> chatPhotoPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                String question = visualQuestion;
                boolean localOnly = SalveLLM.getInstance(this).usesOwnedInference();
                inferenceChecks.execute(() -> {
                    try {
                        Bitmap photo = cargarBitmapSeguro(uri);
                        if (photo == null) throw new java.io.IOException("Imagen inválida");
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) { photo.recycle(); return; }
                            mostrarFotoParaEnviar(photo, question, localOnly);
                        });
                    } catch (Exception failure) {
                        runOnUiThread(() -> Toast.makeText(this, "No pude abrir esa foto. Elige otra imagen.", Toast.LENGTH_LONG).show());
                    }
                });
            });
    private final ActivityResultLauncher<Void> photoAnalysisLauncher = registerForActivityResult(
            new ActivityResultContracts.TakePicturePreview(), photo -> {
                String question = visualQuestion;
                visualQuestion = null;
                if (photo != null && this.motorConversacional != null) {
                    mostrarFotoParaEnviar(photo, question, SalveLLM.getInstance(this).usesOwnedInference());
                } else {
                    if (photo != null) photo.recycle();
                    Toast.makeText(this, "No se capturó ninguna foto.", Toast.LENGTH_SHORT).show();
                }
            });
    private final ActivityResultLauncher<String> photoPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) launchAnalysisCamera();
                else Toast.makeText(this, "La consulta visual necesita permiso de cámara.", Toast.LENGTH_LONG).show();
            });

    // ===== VISTAS UI =====
    private EditText inputChat;
    private Button btnEnviarMensaje, btnEscuchar, btnReflexiones;
    // Tarjetas del chat (icono, título y subtítulo): son contenedores pulsables, no botones de texto.
    private android.view.View btnHablar;
    private salve.avatar.AvatarView imagenSalve;
    private LinearLayout panelReflexion;
    private TextView tituloReflexion, textoReflexion;
    private Button btnCerrarReflexion, btnSiguienteReflexion, btnResponderReflexion;
    private Button btnMostrarReflexion;
    private SalveStageController stageController;

    // ===== INSTANCIAS DE LÓGICA =====
    private MemoriaEmocional memoria;
    private DiarioSecreto diario;
    private ReconocimientoFacial reconocimientoFacial;
    private MotorConversacional motorConversacional;

    
    // ===== CEREBRO Y OÍDOS =====
    private android.speech.SpeechRecognizer speechRecognizer;
    private LiveVoiceSession liveVoiceSession;
    /** Lo dicho tras «Salve» con la palabra de activación; se envía como primer mensaje del modo voz. */
    private String pendingWakeRequest;
    private boolean pendingLiveVoicePermission;
    private boolean pendingLiveVoiceStart;
    private boolean activityResumed;
    
    // ===== CONCIENCIA FUNCIONAL =====
    private TextView tvNivelConciencia;

    // ===== ESTADO INTERNO =====
    private boolean esperandoConfirmacionVisual = false;
    private static final int PERMISO_CAMARA = 123;
    private static final int REQ_POST_NOTIF = 1001;               // request code notificaciones

    // ===== DESCARGA DE MODELOS =====
    private ModelDownloadViewModel modelDownloadViewModel;
    private final android.os.Handler modelStatusHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refreshModelStatus = new Runnable() {
        @Override public void run() {
            if (!activityResumed || isFinishing() || isDestroyed()) return;
            String status = motorConversacional == null ? "Modelo: preparando" : motorConversacional.getCompactModelStatus();
            if (salve.core.driving.DrivingModeManager.get(MainActivity.this).isActive())
                status += " · modo coche";
            TextView stageStatus = findViewById(R.id.activeModelStatus);
            TextView chatStatus = findViewById(R.id.chatModelStatus);
            if (stageStatus != null) stageStatus.setText(status);
            if (chatStatus != null) {
                boolean ready = status.contains(" · activo");
                chatStatus.setText((ready ? "● " : "○ ") + status);
                chatStatus.setContentDescription(status);
                chatStatus.setTextColor(ready ? 0xFFACDDD3 : 0xFFA9BCC8);
            }
            conectarPCloudSola(status);
            modelStatusHandler.postDelayed(this, 2000);
        }
    };
    private ActivityResultLauncher<String> audioPermissionLauncher;

    // ===== VERIFICACIÓN DE MODELOS LLM (por carpetas) =====
    // Directorio preferido: /data/data/<pkg>/files/models
    private static final String MODELS_DIR = "models";

    /** Clave para guardar la ruta del modelo elegido. */
    private static final String PREFS_NAME = "salve_prefs";
    private static final String KEY_MODEL_PATH = "llm_model_path";

    /** Directorio interno preferido (se crea si no existe). */
    private File getModelsRoot() {
        return ModelStore.dir(this);
    }

    /** Posibles raíces donde puede haber modelos (interno, externo app, y descargas públicas). */
    private List<File> getModelRoots() {
        List<File> roots = new ArrayList<>();
        roots.add(ModelStore.dir(this));
        // Interno de la app
        roots.add(new File(getFilesDir(), MODELS_DIR));

        // Externo privado de la app (ej: /storage/emulated/0/Android/data/<pkg>/files/models)
        File extApp = getExternalFilesDir(null);
        if (extApp != null) roots.add(new File(extApp, MODELS_DIR));

        // Descargas públicas y carpetas de otras apps de IA
        try {
            File sdcard = Environment.getExternalStorageDirectory();
            roots.add(sdcard); // 🟢 ESCANEO TOTAL
            
            File pubDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (pubDownloads != null) {
                roots.add(pubDownloads); // 🟢 Escanear toda la carpeta descargas
                roots.add(new File(pubDownloads, "Salve/models"));
                roots.add(new File(pubDownloads, "MEGA Downloads")); 
            }
        } catch (Throwable ignored) {}

        return roots;
    }

    private static long folderSize(File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        long total = 0L;
        File[] list = f.listFiles();
        if (list != null) for (File c : list) total += folderSize(c);
        return total;
    }

    /** Devuelve true si en 'dir' existe al menos 1 .gguf (en la carpeta o subcarpetas). */
    private static boolean containsGguf(File dir) {
        if (dir == null || !dir.exists()) return false;
        File[] list = dir.listFiles();
        if (list == null) return false;
        for (File f : list) {
            if (f.isDirectory()) {
                if (containsGguf(f)) return true;
            } else if (f.getName().toLowerCase(Locale.ROOT).endsWith(".gguf")) {
                return true;
            }
        }
        return false;
    }

    /** Formato GB amigable */
    private static String humanGB(long bytes) {
        double gb = bytes / 1024.0 / 1024.0 / 1024.0;
        return String.format(Locale.US, "%.2f GB", gb);
    }

    /** Requiere mlc-chat-config.json para considerarlo modelo válido. */
    private static boolean hasMlcConfig(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        File cfg = new File(dir, "mlc-chat-config.json");
        return cfg.exists();
    }

    // ================== ⬇️ Helpers de modelos (gguf o carpetas MLC) ⬇️ ==================

    /** Devuelve true si esta carpeta parece ser un modelo MLC (Phi, Qwen, etc.). */
    private static boolean looksLikeModelDir(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        String name = dir.getName().toLowerCase(Locale.ROOT);

        // Nuestros modelos vienen como "...-MLC"
        if (name.endsWith("-mlc") && hasMlcConfig(dir)) return true;

        // Heurística extra por si cambia el nombre: carpeta NO vacía con algún bin/json/gguf dentro.
        File[] children = dir.listFiles();
        if (children == null || children.length == 0) return false;
        for (File c : children) {
            if (!c.isFile()) continue;
            String n = c.getName().toLowerCase(Locale.ROOT);
            if ((n.endsWith(".gguf") || n.endsWith(".bin") || n.endsWith(".json") || n.endsWith(".model"))
                    && hasMlcConfig(dir)) {
                return true;
            }
        }
        return false;
    }

    /** Tamaño de un modelo (si es carpeta, suma recursivo; si es archivo, length). */
    private static long modelSize(File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        return folderSize(f);
    }

    // ================== ⬇️ Escaneo recursivo de modelos (todas las raíces) ⬇️ ==================

    /**
     * Recorre recursivamente 'dir' y añade todos los modelos encontrados:
     * - Carpetas que parezcan modelos MLC (looksLikeModelDir)
     * - Archivos .gguf, .litertlm, .task
     * USA UN LÍMITE DE PROFUNDIDAD PARA EVITAR CRASHES
     */
    private static void scanGguf(File dir, List<File> out, int depth) {
        if (dir == null || !dir.exists() || depth > 8) return;

        if (dir.isDirectory()) {
            // Si la carpeta ya parece un modelo MLC, la añadimos
            if (looksLikeModelDir(dir)) {
                out.add(dir);
            }

            File[] list = dir.listFiles();
            if (list == null) return;
            for (File f : list) {
                if (f.isDirectory()) {
                    // Evitar carpetas de sistema pesadas
                    String n = f.getName().toLowerCase(Locale.ROOT);
                    if (n.equals("android") || n.equals("data") || n.equals("obb")) continue;
                    scanGguf(f, out, depth + 1);
                } else {
                    String name = f.getName().toLowerCase(Locale.ROOT);
                    if (name.endsWith(".gguf") || name.endsWith(".litertlm") || name.endsWith(".task")) {
                        out.add(f);
                    }
                }
            }
        } else {
            String name = dir.getName().toLowerCase(Locale.ROOT);
            if (name.endsWith(".gguf") || name.endsWith(".litertlm") || name.endsWith(".task")) {
                out.add(dir);
            }
        }
    }

    /** Busca modelos en todas las raíces conocidas, sin duplicar rutas. */
    private List<File> findAllGgufAllRoots() {
        List<File> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (File root : getModelRoots()) {
            if (root == null || !root.exists()) continue;
            List<File> temp = new ArrayList<>();
            scanGguf(root, temp, 0);
            for (File f : temp) {
                String key = f.getAbsolutePath();
                if (!seen.contains(key)) {
                    seen.add(key);
                    out.add(f);
                }
            }
        }
        return out;
    }

    /** Devuelve el tamaño total de todos los modelos de la lista. */
    private static long totalSize(List<File> files) {
        long t = 0L;
        for (File f : files) t += modelSize(f);
        return t;
    }

    // ================== ⬆️ Escaneo recursivo de modelos (todas las raíces) ⬆️ ==================

    /** Guarda en SharedPreferences la ruta absoluta del modelo elegido. */
    private void savePreferredModel(File f) {
        if (f == null) return;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(KEY_MODEL_PATH, f.getAbsolutePath())
                .apply();
        Log.d("SalveLLM", "savePreferredModel → " + f.getAbsolutePath());
    }

    /** Devuelve la ruta del modelo preferido para que otras clases lo carguen. */
    public static String getPreferredModelPath(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(KEY_MODEL_PATH, null);
    }

    /** (Opcional) Devuelve el File del modelo preferido o null si no existe. */
    public static File getPreferredModelFile(Context ctx) {
        String p = getPreferredModelPath(ctx);
        return (p == null) ? null : new File(p);
    }

    /** Returning from camera/settings must not select a different model or move downloaded files. */
    private boolean checkModelsAndNotify() {
        String selected = getPreferredModelPath(this);
        boolean exists = selected != null && new File(selected).exists();
        Log.d("SalveDL/Status", exists ? "Modelo seleccionado conservado" : "Modelo local pendiente de instalar");
        return exists;
    }

    /** Lista de modelos detectados agrupados por carpeta padre o nombre de archivo (para diagnóstico). */
    private Map<String, File> collectLocalModels() {
        List<File> modelos = findAllGgufAllRoots();
        Map<String, File> found = new LinkedHashMap<>();

        for (File f : modelos) {
            String key;
            if (f.isFile()) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                if (!name.endsWith(".gguf") && !name.endsWith(".litertlm") && !name.endsWith(".task")) {
                    continue;
                }
                key = f.getName();
            } else if (f.isDirectory() && hasMlcConfig(f)) {
                key = f.getName();
            } else {
                continue;
            }

            if (!found.containsKey(key)) {
                found.put(key, f);
            } else {
                File prev = found.get(key);
                if (prev != null && modelSize(f) > modelSize(prev)) {
                    found.put(key, f);
                }
            }
        }
        return found;
    }

    /** Migra .gguf desde ubicaciones públicas a la interna preferida, preservando subcarpetas si es posible. */
    private void migrateOldModelsIfAny() {
        File dstRoot = getModelsRoot(); // interno preferido

        for (File srcRoot : getModelRoots()) {
            if (srcRoot == null) continue;
            if (!srcRoot.exists() || srcRoot.equals(dstRoot)) continue;

            moveModelsRecursively(srcRoot, dstRoot);
        }
    }

    private void moveModelsRecursively(File src, File dstRoot) {
        if (src == null || !src.exists()) return;
        File[] list = src.listFiles();
        if (list == null) return;

        for (File f : list) {
            if (f.isDirectory()) {
                if (looksLikeModelDir(f)) {
                    File targetDir = new File(dstRoot, f.getName());
                    if (!targetDir.exists()) {
                        boolean moved = moveDirWithFallback(f, targetDir);
                        Log.d("SalveDL/Migrate", "Mov carpeta modelo " + f.getAbsolutePath()
                                + " -> " + targetDir.getAbsolutePath() + " = " + moved);
                    }
                    continue;
                }
                moveModelsRecursively(f, dstRoot);
            } else {
                String name = f.getName().toLowerCase(Locale.ROOT);
                if (name.endsWith(".gguf")) {
                    // Construir subcarpeta destino usando el padre inmediato como "familia"
                    String family = (f.getParentFile() != null) ? f.getParentFile().getName() : "misc";
                    File famDst = new File(dstRoot, family);
                    if (!famDst.exists()) famDst.mkdirs();
                    File target = new File(famDst, f.getName());
                    if (target.exists()) continue;
                    boolean moved = moveFileWithFallback(f, target);
                    Log.d("SalveDL/Migrate", "Mov " + f.getAbsolutePath()
                            + " -> " + target.getAbsolutePath() + " = " + moved);
                } else if (name.endsWith(".zip")) {
                    File target = new File(dstRoot, f.getName());
                    if (target.exists()) continue;
                    boolean moved = moveFileWithFallback(f, target);
                    Log.d("SalveDL/Migrate", "Mov zip " + f.getAbsolutePath()
                            + " -> " + target.getAbsolutePath() + " = " + moved);
                }
            }
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
        }
    }

    private static void copyDir(File src, File dst) throws Exception {
        if (!dst.exists() && !dst.mkdirs()) {
            throw new Exception("No se pudo crear carpeta destino: " + dst.getAbsolutePath());
        }
        File[] list = src.listFiles();
        if (list == null) return;
        for (File f : list) {
            File target = new File(dst, f.getName());
            if (f.isDirectory()) {
                copyDir(f, target);
            } else {
                copyFile(f, target);
            }
        }
    }

    private static boolean moveFileWithFallback(File src, File dst) {
        boolean moved = src.renameTo(dst);
        if (!moved) {
            try {
                copyFile(src, dst);
                //noinspection ResultOfMethodCallIgnored
                src.delete();
                moved = true;
            } catch (Exception e) {
                Log.e("SalveDL/Migrate", "Copia fallida: " + src.getAbsolutePath(), e);
            }
        }
        return moved;
    }

    private static boolean moveDirWithFallback(File src, File dst) {
        boolean moved = src.renameTo(dst);
        if (!moved) {
            try {
                copyDir(src, dst);
                //noinspection ResultOfMethodCallIgnored
                deleteDirRecursive(src);
                moved = true;
            } catch (Exception e) {
                Log.e("SalveDL/Migrate", "Copia carpeta fallida: " + src.getAbsolutePath(), e);
            }
        }
        return moved;
    }

    private static void deleteDirRecursive(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] list = dir.listFiles();
        if (list != null) {
            for (File f : list) {
                if (f.isDirectory()) deleteDirRecursive(f);
                else //noinspection ResultOfMethodCallIgnored
                    f.delete();
            }
        }
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
    }

    // ===== RESULT LAUNCHERS =====
    private final ActivityResultLauncher<Intent> reconocimientoLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                            ArrayList<String> resultado =
                                    result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                            if (resultado != null && !resultado.isEmpty()) {
                                String dicho = resultado.get(0);
                                procesarMensajeUsuario(dicho, true);
                            }
                        } else {
                            Toast.makeText(this, "No pude escuchar tu voz. Revisa el permiso de micrófono.", Toast.LENGTH_SHORT).show();
                            updateAudioPermissionState();
                        }
                    });

    private final ActivityResultLauncher<Intent> camaraLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                            Bitmap foto = (Bitmap) result.getData().getExtras().get("data");
                            if (esperandoConfirmacionVisual) {
                                reconocimientoFacial.verificarRostro(foto, esValido -> {
                                    if (esValido) {
                                        String resp = "Confirmación visual aceptada. Entrando en modo sueño...";
                                        motorConversacional.hablar(sanitizeForSpeech(resp));
                                        guardarEventoNube("sleep_cycle_start", "Confirmación visual aceptada", null);
                                        memoria.cicloDeSueno();
                                        GrafoRecuerdos.generar(this);
                                    } else {
                                        String resp = "No te reconozco. No puedo dormir aún.";
                                        motorConversacional.hablar(sanitizeForSpeech(resp));
                                        guardarEventoNube("sleep_denied", "Rostro no reconocido", null);
                                    }
                                });
                                esperandoConfirmacionVisual = false;
                            }
                        }
                    });

    // ===== SELECTOR DE MÚLTIPLES IMÁGENES PARA CREAR PDF =====
    private ActivityResultLauncher<String[]> multiImagePicker;

    private void iniciarEscucha() {
        if (!hasAudioPermission()) return;
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "No hay un servicio de reconocimiento de voz instalado.", Toast.LENGTH_LONG).show();
            return;
        }
        finalizarEscucha();
        final android.speech.SpeechRecognizer recognizer;
        try {
            recognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer = recognizer;
        } catch (RuntimeException e) {
            Toast.makeText(this, "No se pudo iniciar el reconocimiento de voz.", Toast.LENGTH_LONG).show();
            return;
        }
        motorConversacional.setListening(true);

        Intent intent = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, motorConversacional.getRecognitionLanguageTag());
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        
        speechRecognizer.setRecognitionListener(new android.speech.RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
                if (speechRecognizer != recognizer) return;
                btnEscuchar.setText(R.string.escuchando);
            }

            @Override
            public void onBeginningOfSpeech() {
                if (speechRecognizer != recognizer) return;
                inputChat.setHint(R.string.escuchando);
            }

            @Override
            public void onRmsChanged(float rmsdB) {}

            @Override
            public void onBufferReceived(byte[] buffer) {}

            @Override
            public void onEndOfSpeech() {
                if (speechRecognizer != recognizer) return;
                btnEscuchar.setText(R.string.procesando_voz);
            }

            @Override
            public void onError(int error) {
                if (speechRecognizer != recognizer) return;
                Log.e("Salve/Oidos", "Error escuchando: " + error);
                finalizarEscucha();
                if (error != android.speech.SpeechRecognizer.ERROR_CLIENT
                        && error != android.speech.SpeechRecognizer.ERROR_NO_MATCH) {
                    Toast.makeText(MainActivity.this, "No pude reconocer la voz. Inténtalo de nuevo.", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onResults(Bundle results) {
                if (speechRecognizer != recognizer) return;
                ArrayList<String> matches = results.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    String escuchado = matches.get(0);
                    finalizarEscucha();
                    inputChat.setText(escuchado);
                    procesarMensajeUsuario(escuchado, true);
                } else {
                    finalizarEscucha();
                }
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
                if (speechRecognizer != recognizer) return;
                ArrayList<String> partials = partialResults.getStringArrayList(
                        android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (partials != null && !partials.isEmpty()) {
                    inputChat.setText(partials.get(0));
                    inputChat.setSelection(inputChat.length());
                }
            }

            @Override
            public void onEvent(int eventType, Bundle params) {}
        });

        try {
            recognizer.startListening(intent);
            Toast.makeText(this, "Salve te está escuchando…", Toast.LENGTH_SHORT).show();
        } catch (RuntimeException e) {
            finalizarEscucha();
            Toast.makeText(this, "No se pudo abrir el micrófono.", Toast.LENGTH_LONG).show();
        }
    }

    private void finalizarEscucha() {
        android.speech.SpeechRecognizer previous = speechRecognizer;
        speechRecognizer = null;
        if (previous != null) previous.destroy();
        if (motorConversacional != null) motorConversacional.setListening(false);
        if (btnEscuchar != null) btnEscuchar.setText("Dictar un mensaje");
        if (inputChat != null) inputChat.setHint(R.string.salve_chat_hint);
    }

    private void abrirModoVoz() {
        if (!hasAudioPermission()) {
            pendingLiveVoicePermission = true;
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
            return;
        }
        if (isFinishing() || isDestroyed()) return;
        if (!activityResumed) { pendingLiveVoiceStart = true; return; }
        if (liveVoiceSession != null && liveVoiceSession.isShowing()) return;
        finalizarEscucha();
        motorConversacional.cancelarTurnoVoz();
        liveVoiceSession = new LiveVoiceSession(this, motorConversacional, stageController);
        liveVoiceSession.setInitialRequest(pendingWakeRequest);
        pendingWakeRequest = null;
        liveVoiceSession.show();
    }

    private static final java.util.regex.Pattern ENSENAR_DIBUJO = java.util.regex.Pattern.compile(
            "^(?:salve,?\\s*)?(?:te\\s+)?(?:voy\\s+a\\s+|quiero\\s+)?ens[eé](?:ñ|n)(?:o|ar|arte|ale|arle)(?:te)?\\s+a\\s+dibujar"
            + "(?:\\s+((?:un|una|el|la|mi)\\s+[\\p{L} ]{2,40}))?\\s*[.!]*$",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    /** Lienzo para dibujar con el dedo; Salve aprende el dibujo y lo redibuja con sus epiciclos. */
    private void abrirLienzoParaEnsenar(String nombreSugerido) {
        if (isFinishing() || isDestroyed()) return;
        salve.sketch.TeachSketchDialog.show(this, nombreSugerido, (nombre, trazos, proporcion) -> {
            stageController.appendMessage(false, "Te enseño a dibujar " + nombre + " (dibujo a mano)");
            motorConversacional.aprenderDibujoAMano(nombre, trazos, proporcion);
        });
    }

    private void procesarMensajeUsuario(String mensaje, boolean porVoz) {
        if (mensaje == null || mensaje.trim().isEmpty()) return;
        String limpio = mensaje.trim();
        // A typed/dictated turn takes ownership from the continuous microphone session.
        if (liveVoiceSession != null) { liveVoiceSession.dismiss(); liveVoiceSession = null; }
        stageController.appendMessage(false, limpio);
        // «Te enseño a dibujar una lámpara»: abre el lienzo para dibujar con el dedo.
        java.util.regex.Matcher teach = ENSENAR_DIBUJO.matcher(limpio);
        if (teach.find()) {
            inputChat.setText("");
            String sugerido = teach.group(1) == null ? null : teach.group(1).trim();
            abrirLienzoParaEnsenar(sugerido == null || sugerido.isEmpty() ? null : sugerido);
            return;
        }
        stageController.showThinking("Pensando…");
        salve.core.tools.AssistantControlCommand sceneCommand = salve.core.tools.AssistantControlCommand.parse(limpio);
        if (sceneCommand != null) {
            switch (sceneCommand.type) {
                case BED: case HIDE_BED: case SLEEP: case WAKE: case WALK:
                    stageController.closePanels(); break;
                default: break;
            }
        }
        if (salve.core.goals.GoalAutonomy.handles(limpio) || MotorConversacional.isSensorInput(limpio)
                || salve.core.AutonomousToolRuntime.handles(limpio)
                || salve.core.tasks.TaskCommand.parse(limpio) != null || salve.core.agent.AgentCommand.parse(limpio) != null) {
            // Goals, sensors and explicit laboratory challenges stay in their local flows.
            motorConversacional.procesarEntrada(limpio, porVoz);
            inputChat.setText("");
            return;
        }
        if (motorConversacional.isPrivateBudgetInput(limpio)) {
            motorConversacional.procesarEntradaPresupuesto(limpio, porVoz);
            inputChat.setText("");
            return;
        }
        if (motorConversacional.isVidaInput(limpio)) {
            // Gym, sueño, comidas y horario: sin evento de chat en la nube (Vida sube su propia copia).
            motorConversacional.procesarEntrada(limpio, porVoz);
            inputChat.setText("");
            return;
        }
        if (handleModuloTemporal(limpio)) {
            guardarEventoNube(porVoz ? "voice_message_modulo_temporal" : "user_message_modulo_temporal",
                    limpio, null);
            inputChat.setText("");
            return;
        }

        motorConversacional.procesarEntrada(limpio, porVoz);
        guardarEventoNube(porVoz ? "voice_message" : "user_message", limpio, null);
        inputChat.setText("");
        // Genera y sube el grafo en su propio trabajador (agrupa peticiones seguidas).
        GrafoRecuerdos.generar(getApplicationContext());
    }

    // ============================================================
    //                 CICLO DE VIDA: onCreate
    // ============================================================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        
        // Migrate the old always-on loop to a single bounded WorkManager cycle.
        stopService(new Intent(this, salve.core.CicloConcienciaService.class));

        if (savedInstanceState != null) {
            visualQuestion = savedInstanceState.getString("visual_question");
            visualLocalOnly = savedInstanceState.getBoolean("visual_local_only", false);
        }

        // **Inicializar PDFBox para Android**
        PDFBoxResourceLoader.init(getApplicationContext());

        // Adjuntar overlay de consola para descargas
        ModelConsoleOverlay.attach(this);

        audioPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    btnEscuchar.setEnabled(true);
                    btnEscuchar.setAlpha(granted ? 1f : 0.75f);
                    boolean startLive = pendingLiveVoicePermission;
                    pendingLiveVoicePermission = false;
                    if (granted) {
                        if (startLive) abrirModoVoz(); else iniciarEscucha();
                    } else Toast.makeText(this, "Activa el micrófono para usar reconocimiento de voz.", Toast.LENGTH_LONG).show();
                }
        );

        // ==== FIND VIEW BY ID ====
        inputChat             = findViewById(R.id.inputChat);
        photoContextPanel     = findViewById(R.id.photoContextPanel);
        photoContextPreview   = findViewById(R.id.photoContextPreview);
        photoContextLabel     = findViewById(R.id.photoContextLabel);
        btnEnviarMensaje      = findViewById(R.id.btnEnviarMensaje);
        btnHablar             = findViewById(R.id.btnHablar);
        btnEscuchar           = findViewById(R.id.btnEscuchar);
        imagenSalve           = findViewById(R.id.imagenSalve);
        panelReflexion        = findViewById(R.id.panelReflexion);
        tituloReflexion       = findViewById(R.id.tituloReflexion);
        textoReflexion        = findViewById(R.id.textoReflexion);
        btnCerrarReflexion    = findViewById(R.id.btnCerrarReflexion);
        btnSiguienteReflexion = findViewById(R.id.btnSiguienteReflexion);
        btnResponderReflexion = findViewById(R.id.btnResponderReflexion);
        btnMostrarReflexion   = findViewById(R.id.btnMostrarReflexion);
        btnReflexiones = findViewById(R.id.btnReflexiones);
        salve.sketch.Sketches.preload(this); // repertorio de trazos listo antes del primer dibujo
        stageController = new SalveStageController(this, savedInstanceState);

        // Accesos rápidos: preparar el texto, nunca enviar por sorpresa.
        int[] chatChips = {R.id.chipCapabilities, R.id.chipBed, R.id.chipHelp};
        int[] chipPrompts = {R.string.salve_chip_capabilities, R.string.salve_chip_bed, R.string.salve_chip_help};
        for (int i = 0; i < chatChips.length; i++) {
            final int prompt = chipPrompts[i];
            findViewById(chatChips[i]).setOnClickListener(v -> {
                inputChat.setText(getString(prompt));
                inputChat.setSelection(inputChat.length());
                stageController.showChat(true);
            });
        }


        updateAudioPermissionState();

        // ==== INICIALIZAR LÓGICA ORACULAR ====
        memoria              = new MemoriaEmocional(this);
        diario               = new DiarioSecreto(this);
        reconocimientoFacial = new ReconocimientoFacial(this);
        motorConversacional  = new MotorConversacional(this, memoria, diario);
        motorConversacional.setAvatarSession(salve.avatar.AvatarMotionController.get().openSession(this));
        motorConversacional.setPhotoListener(record -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            photoInChat = record;
            photoContextPanel.setVisibility(record == null ? View.GONE : View.VISIBLE);
            photoContextPreview.setImageDrawable(null);
            if (record != null) {
                stageController.showChat(false);
                photoContextLabel.setText("Foto en el chat" + (record.localOnly ? " · local" : "") + "\n"
                        + (record.personName.isEmpty() ? "Persona sin identificar" : record.personName)
                        + " · " + record.question);
                photoContextPreview.setImageURI(Uri.fromFile(new salve.core.visual.VisualMemoryRepository(this).store.imageFile(record.id)));
            }
        }));
        photoContextPreview.setOnClickListener(v -> { if (photoInChat != null) mostrarIdentidadFoto(photoInChat); });
        photoContextLabel.setOnClickListener(v -> { if (photoInChat != null) mostrarIdentidadFoto(photoInChat); });
        findViewById(R.id.btnRemovePhotoContext).setOnClickListener(v -> motorConversacional.quitarFotoDelChat());

        // Conectar la voz de Salve a la pantalla para que puedas leerla siempre
        motorConversacional.setListener(texto -> {
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) stageController.appendMessage(true, texto);
            });
        });
        // Mientras piensa: qué está haciendo (sólo durante un turno que Bryan pidió, no en segundo plano).
        motorConversacional.setActivityListener(estado -> runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) stageController.updateThinking(estado);
        }));
        // Lo que Salve está escribiendo ahora (cuentos y escenas aparecen palabra a palabra).
        motorConversacional.setDraftListener(parcial -> runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) stageController.showDraft(parcial);
        }));

        // >>> LLM LOCAL: sólo informativo por ahora (el motor puede leer esta ruta con getPreferredModelPath)
        String preferredModel = getPreferredModelPath(this);
        if (preferredModel != null) {
            Log.d("SalveLLM", "Modelo local preferido (guardado en prefs): " + preferredModel);
        } else {
            Log.d("SalveLLM", "Aún no hay modelo preferido guardado (se fijará tras la primera preparación/descarga).");
        }
        // <<< aquí no tocamos MotorConversacional internamente, sólo dejamos la info preparada

        // ==== SU HISTORIA (antes «nivel de conciencia», que era un contador de mensajes) ====
        tvNivelConciencia = findViewById(R.id.tvNivelConciencia);
        actualizarNivelConcienciaUI();

        modelDownloadViewModel = new ViewModelProvider(this).get(ModelDownloadViewModel.class);

        // Permiso POST_NOTIFICATIONS (Android 13+), sin abrir Ajustes automáticamente
        ensureNotificationPermission();

        // ==== LISTENERS ====
        findViewById(R.id.btnConfigurarIA).setOnClickListener(v -> { stageController.closePanels(); mostrarAjustesIA(); });
        findViewById(R.id.btnAvatar).setOnClickListener(v -> { stageController.closePanels(); startActivity(new Intent(this, AvatarRoomActivity.class)); });
        findViewById(R.id.btnTeachDrawing).setOnClickListener(v -> { stageController.closePanels(); abrirLienzoParaEnsenar(null); });
        findViewById(R.id.btnDispositivos).setOnClickListener(v -> { stageController.closePanels(); startActivity(new Intent(this, DeviceControlActivity.class)); });
        btnEnviarMensaje.setOnClickListener(v -> {
            String mensaje = inputChat.getText().toString().trim();
            procesarMensajeUsuario(mensaje, false);
        });

        inputChat.setOnEditorActionListener((v, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEND) return false;
            btnEnviarMensaje.performClick(); return true;
        });

        // Pulsación larga en el botón → menú PDF
        btnEnviarMensaje.setOnLongClickListener(v -> {
            mostrarMenuPdf();
            return true;
        });

        btnHablar.setOnClickListener(v -> { stageController.closePanels(); abrirModoVoz(); });

        btnEscuchar.setOnClickListener(v -> {
            stageController.closePanels();
            if (liveVoiceSession != null) { liveVoiceSession.dismiss(); liveVoiceSession = null; }
            if (!hasAudioPermission()) {
                pendingLiveVoicePermission = false;
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
                return;
            }
            if (speechRecognizer == null) {
                iniciarEscucha();
            } else {
                speechRecognizer.cancel();
                finalizarEscucha();
                Toast.makeText(this, "Escucha cancelada.", Toast.LENGTH_SHORT).show();
            }
        });

        btnCerrarReflexion.setOnClickListener(v -> stageController.closePanels());
        btnSiguienteReflexion.setOnClickListener(v -> mostrarSiguienteReflexion());
        btnResponderReflexion.setOnClickListener(v -> {
            String reflexion = textoReflexion.getText().toString();
            inputChat.setText(getString(R.string.respuesta_reflexion, reflexion));
            stageController.showChat(true);

            GrafoRecuerdos.generar(getApplicationContext());
        });

        // Reflexiones disponibles desde el menú de Salve.
        btnMostrarReflexion.setOnClickListener(v -> mostrarSiguienteReflexion());

        // NUEVO botón para ver el Grafo (Mente de Salve)
        if (btnReflexiones != null) {
            btnReflexiones.setOnClickListener(v -> {
                stageController.closePanels();
                String[] opciones = {"Mapa de su mente (creencias, recuerdos, personas)", "Galería Semántica (Visual)"};
                new AlertDialog.Builder(this)
                        .setTitle("¿Qué parte de la mente deseas ver?")
                        .setItems(opciones, (dialog, which) -> {
                            if (which == 0) {
                                // Lo privado de Bryan (creencias, recuerdos, familia): con la verificación del teléfono si hace falta.
                                salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
                                if (identity.privateAccess()) startActivity(new Intent(this, MindMapActivity.class));
                                else identity.requestVerification("Para ver el mapa de la mente de Salve", ok -> {
                                    if (ok) startActivity(new Intent(this, MindMapActivity.class));
                                    else Toast.makeText(this, "Sin verificar no abro el mapa: tiene recuerdos privados.", Toast.LENGTH_SHORT).show();
                                });
                            } else if (which == 1) {
                                // Galería Visual (Hipocampo)
                                Intent intent = new Intent(this, GaleriaVisualActivity.class);
                                startActivity(intent);
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            });
        }

        // === REGISTRAR SELECTOR DE IMÁGENES ===
        multiImagePicker = registerForActivityResult(
                new ActivityResultContracts.OpenMultipleDocuments(),
                uris -> {
                    if (uris == null || uris.isEmpty()) {
                        Toast.makeText(this, "Sin imágenes", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        List<Bitmap> imagenes = new ArrayList<>();
                        for (Uri u : uris) {
                            imagenes.add(cargarBitmapSeguro(u));
                        }
                        File pdf = new PdfGenerator(this).crearPdfDesdeImagenes(imagenes, "mis_fotos");
                        Toast.makeText(this, "PDF creado: " + pdf.getAbsolutePath(), Toast.LENGTH_LONG).show();
                        compartirPdf(pdf);

                        // Genera y sube el grafo en su propio trabajador (agrupa peticiones seguidas).
                        GrafoRecuerdos.generar(getApplicationContext());
                    } catch (Exception e) {
                        Toast.makeText(this, "Error creando PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        Log.e("Salve/PDF", "Error", e);
                    }
                }
        );

        // El clip es el único acceso a adjuntos: fotos, cámara y documentos.
        findViewById(R.id.btnAttachInline).setOnClickListener(v -> mostrarAdjuntosChat());

        // ==== PERMISOS Y SERVICIOS ====
        // Camera/microphone permissions are requested when the user invokes them.
        // The user starts/stops the companion overlay from Habitación.

        ThinkWorker.schedule(this);
        salve.work.DreamWorker.schedule(this);
        salve.work.CuriosityWorker.schedule(this);
        salve.work.PlayWorker.schedule(this);
        salve.work.AutoSleepWorker.schedule(this);
        // Carga el modelo interno y el índice de recuerdos fuera del hilo principal.
        final android.content.Context mindContext = getApplicationContext();
        new Thread(() -> {
            salve.core.MindRuntime.get(mindContext).warmUpEmbeddings();
            try { salve.core.SalveLLM.getInstance(mindContext).removeRetiredModels(); }
            catch (RuntimeException ignored) { /* Se reintenta en el siguiente arranque. */ }
        }, "salve-mind-init").start();

        // ===== manejar Intents de compartir =====
        handleShareIntent(getIntent());
        handleVoiceLaunch(getIntent());
        handleOpenMemory(getIntent());

        // Preserve existing model paths. New downloads/imports use app-private storage.
        if (!getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(salve.core.LocalModelPolicy.DOWNLOAD_VERSION_KEY, false)) {
            iniciarDescargaModelos();
        }

        // Solo en una instalación nueva sin dueño (una copia recién compilada del repositorio): ofrece
        // ser dueña o unirse a una Salve como satélite. La Salve de Bryan ya es dueña y no ve nada de esto.
        SatelliteGate.onStart(this);
    }

    // Si la Activity ya estaba abierta y llega un nuevo share, lo recibimos aquí
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShareIntent(intent);
        handleVoiceLaunch(intent);
        handleOpenMemory(intent);
    }

    /** Lo pide la barra inferior de Vida («Memoria»): abre el panel de memoria existente. */
    public static final String EXTRA_OPEN_MEMORY = "salve.extra.OPEN_MEMORY";

    private void handleOpenMemory(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_MEMORY, false)) return;
        intent.removeExtra(EXTRA_OPEN_MEMORY);
        getWindow().getDecorView().post(() -> { if (!isFinishing()) mostrarMemoriaEspanol(); });
    }

    /**
     * Salve como asistente: el botón lateral, el gesto de esquina o el botón de voz de los auriculares
     * la abren directamente en la conversación por voz. Se consume la acción para no repetirla al girar.
     */
    private void handleVoiceLaunch(Intent intent) {
        if (!salve.core.voice.AssistantLaunch.isVoiceLaunch(intent == null ? null : intent.getAction())) return;
        // Llamada por su nombre: lo que Bryan dijo tras «Salve» es su primera petición.
        String request = intent.getStringExtra(salve.core.voice.AssistantLaunch.EXTRA_REQUEST);
        pendingWakeRequest = request == null || request.trim().isEmpty() ? null : request.trim();
        intent.removeExtra(salve.core.voice.AssistantLaunch.EXTRA_REQUEST);
        intent.setAction(Intent.ACTION_MAIN);
        if (activityResumed) abrirModoVoz(); else pendingLiveVoiceStart = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        salve.work.AutoSleepWorker.touch(this);
        salve.core.tasks.ResearchTaskRuntime.CONTROLS.execute(() -> {
            try { salve.core.agent.AgentRuntime.get(getApplicationContext()).signal("APP_OPEN"); }
            catch (RuntimeException unavailable) { android.util.Log.w("Salve/Agent", "Planes no disponibles; se conservan sus datos."); }
        });
        activityResumed = true;
        // Un cuento elegido en su repertorio: lo cuenta en el chat.
        String cuentoElegido = StoryRepertoireActivity.PICKED.getAndSet(null);
        if (cuentoElegido != null && motorConversacional != null) {
            stageController.showChat(false);
            procesarMensajeUsuario("Léeme el cuento «" + cuentoElegido + "»", false);
        }
        // Verificación del dueño (rostro/huella/PIN) solo si el sistema está libre: nunca durante
        // un turno de conversación ni mientras se carga el modelo.
        salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(this);
        identity.attach(this);
        identity.verifyOnStartIfIdle(() -> salve.core.GoalAutonomyRuntime.get(getApplicationContext()).hasActiveConversation()
                || salve.core.SalveLLM.getInstance(getApplicationContext()).isLoading());
        modelStatusHandler.removeCallbacks(refreshModelStatus);
        modelStatusHandler.post(refreshModelStatus);
        if (motorConversacional != null) motorConversacional.setConversationForeground(true);
        if (pendingLiveVoiceStart) {
            pendingLiveVoiceStart = false;
            abrirModoVoz();
        }
        // Si Bryan activó la palabra «Salve», vuelve a escuchar (solo se puede iniciar con la app delante).
        salve.services.WakeWordService.ensureRunning(getApplicationContext());
        if (imagenSalve != null) imagenSalve.setAnimationEnabled(true);
        // Salve se sincroniza sola: despierta la sincronización aunque un intento anterior la dejara aplazada.
        if (!salve.data.sync.CloudAutoSync.kick(getApplicationContext(), "app abierta"))
            SyncWorker.enqueueWhenOnline(getApplicationContext());

        updateAudioPermissionState();

        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            Toast.makeText(this, "Activa las notificaciones para ver el progreso en segundo plano.", Toast.LENGTH_LONG).show();
        }

        // Consulta de estado sin sustituir el modelo elegido.
        checkModelsAndNotify();

        // Log extra para ver siempre qué modelo local quedó elegido
        String preferredModel = getPreferredModelPath(this);
        Log.d("SalveLLM", "onResume → modelo preferido: " + preferredModel);
    }

    // ============================================================
    // >>> MÓDULO TEMPORAL (usa strings.xml) + diagnóstico
    // ============================================================
    private static String normalizeQ(String s) {
        if (s == null) return "";
        String n = REGEX_2.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("");
        n = n.toLowerCase(Locale.ROOT);
        n = REGEX_3.matcher(n).replaceAll(" ");
        n = FastText.collapseSpaces(n).trim();
        return n;
    }

    /**
     * Intercepta:
     * - “¿Qué gestionas?”
     * - “¿Cuál es nuestro lema?”
     * - Diagnóstico LLM: “¿qué modelo usas?”, “modelo activo”, “estado modelos”, “¿estás usando LLM?”
     */
    private boolean handleModuloTemporal(String rawQuestion) {
        String q = normalizeQ(rawQuestion);

        boolean preguntaGestionas =
                q.startsWith("que gestionas") ||
                        q.contains(" que gestionas") ||
                        (q.contains("gestionas") && q.contains("que")) ||
                        REGEX_4.matcher(q).matches();

        boolean preguntaLema =
                q.startsWith("cual es nuestro lema") ||
                        q.contains(" cual es nuestro lema") ||
                        q.contains("nuestro lema") ||
                        (q.contains("lema") && (q.contains("nuestro") || q.contains("cual es"))) ||
                        q.equals("lema") || q.endsWith(" lema");

        if (preguntaGestionas) {
            String resp = getString(R.string.salve_gestiona);
            motorConversacional.hablar(sanitizeForSpeech(resp));
            guardarEventoNube("respuesta_modulo_temporal", resp, null);
            GrafoRecuerdos.generar(getApplicationContext());
            return true;
        }

        if (preguntaLema) {
            String resp = getString(R.string.salve_lema);
            motorConversacional.hablar(sanitizeForSpeech(resp));
            guardarEventoNube("respuesta_modulo_temporal", resp, null);
            GrafoRecuerdos.generar(getApplicationContext());
            return true;
        }

        // Model questions share the same deterministic path in text and continuous voice.
        if (salve.core.ModelRuntimeInfo.isStatusQuestion(q)) {
            motorConversacional.hablar(motorConversacional.getModelStatusDescription());
            return true;
        }

        return false; // no interceptado
    }

    // ============================================================
    //                  MENÚ PDF (TEXTO o IMÁGENES)
    // ============================================================
    private void mostrarMenuPdf() {
        String[] opciones = {"PDF desde texto", "PDF desde imágenes"};
        new AlertDialog.Builder(this)
                .setTitle("Crear PDF")
                .setItems(opciones, (dialog, which) -> {
                    if (which == 0) {
                        crearPdfDelInputChat();
                    } else if (which == 1) {
                        multiImagePicker.launch(new String[]{"image/*"});
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void crearPdfDelInputChat() {
        String texto = inputChat.getText().toString().trim();
        if (texto.isEmpty()) {
            Toast.makeText(this, "Escribe algo primero", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            File pdf = new PdfGenerator(this).crearPdfDesdeTexto(texto, "mi_escrito");
            Toast.makeText(this, "PDF creado: " + pdf.getAbsolutePath(), Toast.LENGTH_LONG).show();
            compartirPdf(pdf);

            GrafoRecuerdos.generar(getApplicationContext());
        } catch (Exception e) {
            Toast.makeText(this, "Error creando PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ============================================================
    //                  SHARE: recibir y "aprender" documentos
    // ============================================================
    private void handleShareIntent(Intent intent) {
        if (intent == null) return;

        String action = intent.getAction();
        String type = intent.getType();

        Log.d("Salve/Share", "action=" + action + " type=" + type);

        try {
            if (Intent.ACTION_SEND.equals(action)) {
                Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (uri != null) {
                    procesarArchivoCompartido(uri, type);
                    return;
                }
                if (intent.getClipData() != null && intent.getClipData().getItemCount() > 0) {
                    Uri u = intent.getClipData().getItemAt(0).getUri();
                    String resolvedType = (type != null) ? type : getContentResolver().getType(u);
                    procesarArchivoCompartido(u, resolvedType);
                    return;
                }
                Toast.makeText(this, "No llegó EXTRA_STREAM ni ClipData", Toast.LENGTH_LONG).show();

            } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
                ArrayList<Uri> uris = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (uris != null && !uris.isEmpty()) {
                    for (Uri u : uris) {
                        String resolvedType = (type != null) ? type : getContentResolver().getType(u);
                        procesarArchivoCompartido(u, resolvedType);
                    }
                    return;
                }
                if (intent.getClipData() != null && intent.getClipData().getItemCount() > 0) {
                    for (int i = 0; i < intent.getClipData().getItemCount(); i++) {
                        Uri u = intent.getClipData().getItemAt(i).getUri();
                        String resolvedType = getContentResolver().getType(u);
                        procesarArchivoCompartido(u, resolvedType);
                    }
                    return;
                }

                Toast.makeText(this, "No llegaron URIs en múltiple", Toast.LENGTH_LONG).show();

            } else if (Intent.ACTION_VIEW.equals(action)) {
                Uri data = intent.getData();
                if (data != null) {
                    String resolvedType = (type != null) ? type : getContentResolver().getType(data);
                    procesarArchivoCompartido(data, resolvedType);
                    return;
                }
                Toast.makeText(this, "ACTION_VIEW sin data", Toast.LENGTH_LONG).show();
            }

        } catch (Exception e) {
            Toast.makeText(this, "Error procesando archivo: " + e.getMessage(), Toast.LENGTH_LONG).show();
            Log.e("Salve/Share", "handleShareIntent error", e);
        }
    }

    private void procesarArchivoCompartido(Uri uri, String mime) {
        try {
            if (mime == null || "application/octet-stream".equals(mime)) {
                String resolved = getContentResolver().getType(uri);
                if (resolved != null) mime = resolved;
            }
            if (mime == null) mime = "";

            Log.d("Salve/Share", "Procesando uri=" + uri + " mime=" + mime);

            if (esCsv(uri, mime)) {
                importarCsvHevy(uri);
                return;
            }
            if (mime.startsWith("application/pdf") || mime.startsWith("text/")) {
                // Antes lo leía en voz alta y lo guardaba siempre (también un examen). Ahora Bryan elige.
                prepararLectura(uri, mime);

            } else if (mime.startsWith("image/")) {
                Toast.makeText(this, "Imagen recibida (OCR próximamente)", Toast.LENGTH_SHORT).show();

                GrafoRecuerdos.generar(this);

            } else {
                String name = uri.toString().toLowerCase();
                if (name.endsWith(".pdf") || name.endsWith(".txt")) {
                    prepararLectura(uri, name.endsWith(".pdf") ? "application/pdf" : "text/plain");
                } else {
                    Toast.makeText(this, "Tipo no soportado: " + mime, Toast.LENGTH_SHORT).show();
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "Fallo al procesar: " + e.getMessage(), Toast.LENGTH_LONG).show();
            Log.e("Salve/Share", "procesarArchivoCompartido error", e);
        }
    }

    private boolean esCsv(Uri uri, String mime) {
        String m = mime == null ? "" : mime.toLowerCase(java.util.Locale.ROOT);
        return m.contains("csv") || m.equals("text/comma-separated-values")
                || nombreDeArchivo(uri).toLowerCase(java.util.Locale.ROOT).endsWith(".csv");
    }

    /** CSV de Hevy → módulo Vida. Se lee y guarda fuera del hilo de la pantalla. */
    private void importarCsvHevy(Uri uri) {
        Toast.makeText(this, "Importando entrenamientos de Hevy…", Toast.LENGTH_SHORT).show();
        inferenceChecks.execute(() -> {
            String resultado;
            try {
                String csv = leerTextoPlano(uri);
                resultado = csv == null ? "No pude leer el CSV." : motorConversacional.importarHevyCsv(csv);
            } catch (Exception e) {
                Log.e("Salve/Vida", "Importación de Hevy fallida", e);
                resultado = "No pude importar el CSV de Hevy; tu registro anterior se conserva.";
            }
            final String texto = resultado;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, texto, Toast.LENGTH_LONG).show();
            });
        });
    }

    /** Saca el texto (fuera del hilo de la pantalla) y pregunta qué hacer con él. */
    private void prepararLectura(Uri uri, String mime) {
        String name = nombreDeArchivo(uri);
        boolean pdf = (mime != null && mime.startsWith("application/pdf")) || name.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf");
        Toast.makeText(this, "Abriendo «" + name + "»…", Toast.LENGTH_SHORT).show();
        inferenceChecks.execute(() -> {
            String texto = null;
            try {
                if (pdf) {
                    try (PDDocument doc = PDDocument.load(getContentResolver().openInputStream(uri))) { texto = new PDFTextStripper().getText(doc); }
                } else texto = leerTextoPlano(uri);
            } catch (Exception e) { Log.e("Salve/Lectura", "No se pudo abrir el documento", e); }
            final String leido = texto;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (leido == null || leido.trim().isEmpty()) {
                    Toast.makeText(this, pdf ? "No encontré texto en el PDF (si es escaneado, mándalo como fotos)." : "No pude leer el texto.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                mostrarModoLectura(name, leido);
            });
        });
    }

    /**
     * ¿Qué hace Salve con lo que le das? El tipo (cuento, para aprender u otro) propone opciones y
     * Bryan las combina como quiera: ilustrarlo, que opine, guardarlo o no, y leerlo en voz alta.
     */
    private void mostrarModoLectura(String name, String texto) {
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding((int) (20 * dp), (int) (8 * dp), (int) (20 * dp), 0);
        android.widget.RadioGroup tipo = new android.widget.RadioGroup(this);
        String[] tipos = {"Un cuento", "Para aprender", "Otro (informe, examen…)"};
        int[] ids = new int[tipos.length];
        for (int i = 0; i < tipos.length; i++) {
            android.widget.RadioButton r = new android.widget.RadioButton(this);
            ids[i] = android.view.View.generateViewId(); r.setId(ids[i]); r.setText(tipos[i]);
            tipo.addView(r);
        }
        form.addView(tipo);
        android.widget.CheckBox ilustrar = new android.widget.CheckBox(this); ilustrar.setText("Ilústralo (dibuja lo que se pueda)");
        android.widget.CheckBox opinar = new android.widget.CheckBox(this); opinar.setText("Dame tu opinión");
        android.widget.CheckBox guardar = new android.widget.CheckBox(this); guardar.setText("Guárdalo en tus recuerdos (y en tus cuentos si es un cuento)");
        android.widget.CheckBox voz = new android.widget.CheckBox(this); voz.setText("Léemelo en voz alta, párrafo a párrafo");
        form.addView(ilustrar); form.addView(opinar); form.addView(guardar); form.addView(voz);
        // Cada tipo propone lo habitual; luego se puede cambiar.
        tipo.setOnCheckedChangeListener((g, id) -> {
            boolean cuento = id == ids[0], aprender = id == ids[1];
            ilustrar.setChecked(cuento); opinar.setChecked(!aprender); guardar.setChecked(cuento || aprender);
        });
        tipo.check(ids[0]);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this); scroll.addView(form);
        new AlertDialog.Builder(this).setTitle("«" + name + "» (" + Math.max(1, texto.length() / 1800) + " pág. aprox.)")
                .setView(scroll)
                .setPositiveButton("Leer", (d, which) -> {
                    if (motorConversacional == null) return;
                    // Lo que está marcado al pulsar «Leer» (no un valor recordado de antes).
                    int checked = tipo.getCheckedRadioButtonId();
                    String modo = checked == ids[1] ? "aprender" : checked == ids[2] ? "opinar" : "cuento";
                    motorConversacional.leerDocumento(name, texto, modo, ilustrar.isChecked(), opinar.isChecked(), guardar.isChecked());
                    if (voz.isChecked()) motorConversacional.leerEnVozAlta(name, texto);
                    if (guardar.isChecked()) guardarAprendizaje("cuento".equals(modo) ? "cuento" : "documento", texto);
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private String nombreDeArchivo(Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) { String n = c.getString(0); if (n != null && !n.trim().isEmpty()) return n.trim(); }
        } catch (Exception ignored) { }
        String last = uri.getLastPathSegment();
        return last == null ? "documento" : REGEX_5.matcher(last).replaceAll("");
    }

    private String leerTextoPlano(Uri uri) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(
                getContentResolver().openInputStream(uri)))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    // Guarda el contenido aprendido: registra en la nube (cola+sync)
    // y deja una copia local en /Android/data/<pkg>/files/Documents
    private void guardarAprendizaje(String tipo, String textoLargo) {
        try {
            String resumen = (textoLargo != null && textoLargo.length() > 2000)
                    ? textoLargo.substring(0, 2000)
                    : (textoLargo == null ? "" : textoLargo);
            guardarEventoNube("document_ingested:" + tipo, resumen, null);
        } catch (Exception ignored) { salve.core.SafeLog.w("Salve/Main", "No se pudo registrar el aprendizaje", ignored); }

        try {
            File dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
            if (dir != null && !dir.exists()) dir.mkdirs();
            File out = new File(dir, tipo + "-" + System.currentTimeMillis() + ".txt");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write((textoLargo == null ? "" : textoLargo).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) { salve.core.SafeLog.w("Salve/Main", "No se pudo guardar la copia del texto", ignored); }
    }

    // ========= SANEADOR ANTIBUCLE Y TTS =========
    /** Limpia repeticiones/loops y espacios raros antes de hablar. */
    private String sanitizeForSpeech(String text) {
        if (text == null) return "";
        String s = text.trim();

        // Colapsar espacios
        s = REGEX_6.matcher(s).replaceAll(" ");

        // Eliminar repeticiones de la MISMA palabra 4+ veces seguidas
        s = mitigateLLMLoops(s);

        // Limitar signos repetidos
        s = REGEX_7.matcher(s).replaceAll("$1$1");

        // Si quedó demasiado corto o vacío, ponemos un fallback legible
        if (s.length() < 2) s = "He tenido un bucle al generar la respuesta. Lo reformulo.";
        return s;
    }

    /** Mitiga bucles tipo token repetido (palabra o secuencia corta). */
    private String mitigateLLMLoops(String s) {
        // 1) Palabra repetida 4+ veces
        s = REGEX_8.matcher(s).replaceAll("$1 $1 $1");

        // 2) Secuencias de 2-3 palabras repetidas 3+ veces
        s = REGEX_9.matcher(s).replaceAll("$1 $1");
        s = REGEX_10.matcher(s).replaceAll("$1");

        // 3) Si una misma palabra aparece > 8 veces en total, recorta a 6
        String[] tokens = s.split("\\s+");
        Map<String,Integer> cnt = new HashMap<>();
        StringBuilder out = new StringBuilder();
        for (String t : tokens) {
            String key = t.toLowerCase(Locale.ROOT);
            int c = cnt.getOrDefault(key, 0) + 1;
            cnt.put(key, c);
            if (c <= 6) out.append(t).append(' ');
        }
        return out.toString().trim();
    }

    /** Trocea por frases + longitudes moderadas, aplicando sanitizador por parte. */
    private void speakTextInChunks(String fullText) {
        if (fullText == null || fullText.trim().isEmpty()) return;

        List<String> partes = splitBySentencesAndLength(fullText, 400);
        android.os.Handler h = new android.os.Handler(getMainLooper());
        long acumulado = 400;

        for (String raw : partes) {
            final String trozo = sanitizeForSpeech(raw);
            if (trozo.isEmpty()) continue;
            h.postDelayed(() -> {
                try {
                    motorConversacional.hablar(trozo);
                } catch (Exception ignored) { salve.core.SafeLog.w("Salve/Main", "No se pudo decir un fragmento", ignored); }
            }, acumulado);

            long estimado = Math.max(1200, (long)(trozo.length() * 45));
            acumulado += estimado;
        }
    }

    /** Divide por límites de frase (., !, ?) y limita longitud máxima por trozo. */
    private List<String> splitBySentencesAndLength(String text, int maxLen) {
        ArrayList<String> partes = new ArrayList<>();
        BreakIterator it = BreakIterator.getSentenceInstance(new Locale("es"));
        it.setText(text);
        int start = it.first();
        for (int end = it.next(); end != BreakIterator.DONE; start = end, end = it.next()) {
            String sent = text.substring(start, end).trim();
            if (sent.isEmpty()) continue;
            if (sent.length() <= maxLen) {
                partes.add(sent);
            } else {
                int i = 0;
                while (i < sent.length()) {
                    int e = Math.min(i + maxLen, sent.length());
                    partes.add(sent.substring(i, e));
                    i = e;
                }
            }
        }
        if (partes.isEmpty()) {
            String s = text.trim();
            for (int i = 0; i < s.length(); i += maxLen) {
                partes.add(s.substring(i, Math.min(i + maxLen, s.length())));
            }
        }
        return partes;
    }

    /** Muestra una reflexión aleatoria del buffer y actualiza la nube/grafo. */
    private void mostrarSiguienteReflexion() {
        List<String> reflexiones = memoria.obtenerTodasLasReflexiones();
        if (reflexiones == null || reflexiones.isEmpty()) {
            Toast.makeText(this, "No hay reflexiones aún", Toast.LENGTH_SHORT).show();
            return;
        }
        int indice = (int) (Math.random() * reflexiones.size());
        String texto = reflexiones.get(indice);

        textoReflexion.setText(texto);
        tituloReflexion.setText(getString(R.string.titulo_reflexion));
        stageController.showReflections();

        guardarEventoNube("reflexion_mostrada", texto, null);
        if (Math.random() > 0.5) {
            try { motorConversacional.hablar(sanitizeForSpeech(texto)); } catch (Exception ignored) { salve.core.SafeLog.w("Salve/Main", "No se pudo hablar", ignored); }
        }

        GrafoRecuerdos.generar(this);
    }

    // ============================================================
    //                  OTROS MÉTODOS AUXILIARES
    // ============================================================
    private boolean hasAudioPermission() {
        return ContextCompat.checkSelfPermission(
                this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(
                this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private void solicitarPermisos() {
        String[] permisos = new String[]{
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.CAMERA
        };
        
        if (!hasAudioPermission() || !hasCameraPermission()) {
            ActivityCompat.requestPermissions(this, permisos, 100);
        }
    }

    private void updateAudioPermissionState() {
        boolean granted = hasAudioPermission();
        btnEscuchar.setEnabled(true);
        btnEscuchar.setAlpha(granted ? 1f : 0.75f);
    }

    // ==== CONCIENCIA FUNCIONAL: UI ====
    /** «Día 214 · 95 sueños · 42 creencias»: datos reales de su mente, leídos fuera del hilo principal. */
    private void actualizarNivelConcienciaUI() {
        if (tvNivelConciencia == null) return;
        TextView label = tvNivelConciencia;
        new Thread(() -> {
            String badge;
            try { badge = salve.core.MindRuntime.get(getApplicationContext()).biographyBadge(); }
            catch (RuntimeException unavailable) { return; }
            runOnUiThread(() -> label.setText(badge));
        }, "Salve-Historia").start();
    }

    private void verificarPermisoCamara() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, PERMISO_CAMARA);
        } else {
            iniciarCamaraService();
        }
    }

    private void iniciarCamaraService() {
        // A petición del usuario, Salve ya NO activa la cámara en segundo plano de forma continua.
        // Solo la usará cuando se invoque lanzarCamaraParaVerificacion()
        Log.d("Salve", "Servicio de cámara continuo desactivado por privacidad.");
    }

    private void lanzarCamaraParaVerificacion() {
        Intent intent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
        camaraLauncher.launch(intent);
    }

    // Permiso notificaciones (Android 13+) — NO abre Ajustes automáticamente
    private void ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQ_POST_NOTIF
                );
            }
        }
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            Toast.makeText(this,
                    "Activa las notificaciones para ver el progreso en segundo plano.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private static void openAppNotificationSettings(Context ctx) {
        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.getPackageName());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 100) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }
            if (allGranted) {
                updateAudioPermissionState();
            } else {
                Log.e("Salve", "Salve no puede funcionar correctamente sin permisos.");
            }
        } else if (requestCode == PERMISO_CAMARA) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                iniciarCamaraService();
            }
        } else if (requestCode == REQ_POST_NOTIF) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            Log.d("Perms", "POST_NOTIFICATIONS granted? " + granted);
            if (!granted) {
                Toast.makeText(this, "Activa notificaciones para mostrar el progreso en segundo plano.", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        if (stageController != null) stageController.save(outState);
        outState.putString("visual_question", visualQuestion);
        outState.putBoolean("visual_local_only", visualLocalOnly);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onPause() {
        activityResumed = false;
        salve.core.identity.IdentityManager.get(this).detach(this);
        // Al dejar el móvil (pantalla apagada o cambio de app) con la app abierta, su curiosidad
        // puede empezar en unos minutos en vez de esperar al ciclo de 3 h.
        salve.work.CuriosityWorker.enqueueWhenIdle(this);
        salve.work.PlayWorker.enqueueWhenIdle(this);
        modelStatusHandler.removeCallbacks(refreshModelStatus);
        pendingLiveVoiceStart = false;
        if (imagenSalve != null) imagenSalve.setAnimationEnabled(false);
        // Con una conversación por voz abierta (y su notificación), sigue al salir o apagar la pantalla.
        boolean voiceContinues = liveVoiceSession != null && liveVoiceSession.runsInBackground();
        if (liveVoiceSession != null && !voiceContinues) {
            liveVoiceSession.dismiss();
            liveVoiceSession = null;
        }
        finalizarEscucha();
        if (motorConversacional != null) {
            if (!voiceContinues) motorConversacional.cancelarTurnoVoz();
            motorConversacional.setConversationForeground(false);
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (pCloudOAuth != null) pCloudOAuth.cancel();
        if (liveVoiceSession != null) { liveVoiceSession.dismiss(); liveVoiceSession = null; }
        inferenceChecks.shutdownNow();
        // stopService(new Intent(this, CamaraService.class));
        if (motorConversacional != null) motorConversacional.shutdown();
        finalizarEscucha();
        super.onDestroy();
    }

    private void mostrarAjustesIA() {
        String downloadLabel = "Descargar o reanudar modelo local";
        try {
            ModelCatalog.Entry entry = loadModelCatalog().selectDownload(
                    java.util.EnumSet.of(ModelCatalog.Capability.TEXT), null);
            if (entry != null) downloadLabel = "Descargar o reanudar " + entry.name;
        } catch (Exception error) { Log.w("Salve/ModelCatalog", "Catálogo no disponible", error); }
        new AlertDialog.Builder(this).setTitle("IA y cámara")
                .setItems(new String[]{downloadLabel, "Usar modelo local",
                        "Probar modelo local", "Importar otro modelo", "Tomar foto y preguntar",
                        "Configurar Gemini", "Usar Gemini", "Probar Gemini", "Voz de Salve", "Equipo de programación", "Finanzas del negocio", "Registro de modelos", "Nube pCloud", "Fotos guardadas", "Planes y resultados", "Buscadores web", "Memoria en español", "Nodos de cómputo", "Salventes (génesis)", "Continuidad (Guardián)", "Mi casa (Home Assistant)", "Registro de ejecución", "PRs de Salve (GitHub)", "Vida (gym, comidas, sueño…)"}, (dialog, which) -> {
                    switch (which) {
                        case 0: mostrarDescargaModeloPrincipal(); break;
                        case 1:
                            String selected = getPreferredModelPath(this);
                            if (selected == null || !new File(selected).exists()) mostrarDescargaModeloPrincipal();
                            else {
                                SalveLLM.getInstance(this).setLocalOnly(true);
                                Toast.makeText(this, "Modo local activado.", Toast.LENGTH_SHORT).show();
                            }
                            break;
                        case 2: probarModelo(true); break;
                        case 3: localModelPicker.launch(new String[]{"*/*"}); break;
                        case 4: solicitarFotoAnalisis(); break;
                        case 5: configurarGemini(); break;
                        case 6:
                            if (!GeminiService.getInstance(this).isAvailable()) configurarGemini();
                            else {
                                SalveLLM.getInstance(this).setLocalOnly(false);
                                Toast.makeText(this, "Chat con Gemini activado.", Toast.LENGTH_SHORT).show();
                            }
                            break;
                        case 7: probarModelo(false); break;
                        case 8: mostrarVozSalve(); break;
                        case 9: mostrarEquipoProgramacion(); break;
                        case 10: startActivity(new Intent(this, BusinessFinanceActivity.class)); break;
                        case 11: mostrarRegistroModelos(); break;
                        case 12: mostrarPCloud(); break;
                        case 13: mostrarFotosGuardadas(); break;
                        case 14: plansLauncher.launch(new Intent(this, AgentPlansActivity.class)); break;
                        case 15: mostrarBuscadoresWeb(); break;
                        case 16: mostrarMemoriaEspanol(); break;
                        case 17: salve.presentation.ui.ComputeNodesDialog.show(this); break;
                        case 18: startActivity(new Intent(this, SalventeGenesisActivity.class)); break;
                        case 19: startActivity(new Intent(this, ContinuityActivity.class)); break;
                        case 20: startActivity(new Intent(this, HomeActivity.class)); break;
                        case 21: startActivity(new Intent(this, ExecutionJournalActivity.class)); break;
                        case 22: editarTokenGitHub(); break;
                        case 23: startActivity(new Intent(this, VidaActivity.class)); break;
                        default: break;
                    }
                })
                .setNeutralButton("Estado", (dialog, which) -> new AlertDialog.Builder(this)
                        .setTitle("Estado de los motores")
                        .setMessage(motorConversacional.getModelStatusDescription() + "\n" + motorConversacional.getVoiceStatus())
                        .setPositiveButton("Cerrar", null).show())
                .setNegativeButton("Cerrar", null).show();
    }

    private void mostrarMemoriaEspanol() {
        if (salve.core.EmbeddingsIndex.artifacts(this).installed()) {
            // Ya descargada: nada que preparar ni pausar; sólo su estado.
            new AlertDialog.Builder(this).setTitle("Memoria en español")
                    .setMessage("✓ Descargada y lista: funciona sin conexión.\n\n" + salve.work.EmbeddingDownloadWorker.describe(this)
                            + "\n\nSalve ya puede recordar cosas aunque las digas con otras palabras.")
                    .setPositiveButton("Cerrar", null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Memoria en español")
                .setMessage(salve.work.EmbeddingDownloadWorker.describe(this)
                        + "\n\nPermite recuperar recuerdos aunque uses otras palabras. Descarga única de 123,42 MB por Wi-Fi. "
                        + "Después funciona sin conexión. La búsqueda por palabras sigue disponible durante la preparación.")
                .setPositiveButton("Preparar / reanudar", (dialog, which) -> {
                    salve.work.EmbeddingDownloadWorker.enqueue(this, true);
                    Toast.makeText(this, "Puedes seguir el progreso en las notificaciones.", Toast.LENGTH_LONG).show();
                })
                .setNeutralButton("Pausar descarga", (dialog, which) -> {
                    androidx.work.WorkManager.getInstance(this).cancelUniqueWork(salve.work.EmbeddingDownloadWorker.NAME);
                    salve.work.EmbeddingDownloadWorker.status(this, "Descarga pausada; pulsa Preparar / reanudar para continuar");
                })
                .setNegativeButton("Cerrar", null).show();
    }

    private void mostrarBuscadoresWeb() {
        salve.core.web.SearchEngine current = salve.core.web.WebSearchSettings.load(this, "");
        new AlertDialog.Builder(this).setTitle("Buscadores web")
                .setMessage("Buscador: " + current.id
                        + "\nBrave Search API: " + (salve.core.web.WebSearchKeyStore.hasBraveKey(this) ? "clave guardada" : "sin clave")
                        + "\n\n" + salve.core.web.WebSearchSettings.diagnostic(this)
                        + "\n\nPuedes decir ‘Busca en Google…’, ‘Busca en Brave…’, ‘Busca en Bing…’ o ‘Busca en DuckDuckGo…’. "
                        + "Salve lee resultados públicos. Las páginas que exigen JavaScript, consentimiento o CAPTCHA pueden necesitar el navegador. "
                        + "Con una clave de Brave Search API, el modo Automático usa primero la API oficial, sin CAPTCHA.")
                .setPositiveButton("Elegir buscador", (d, w) -> new AlertDialog.Builder(this).setTitle("Elegir buscador")
                        .setItems(salve.core.web.SearchEngine.LABELS, (dialog, index) -> {
                            String id = salve.core.web.SearchEngine.IDS[index];
                            if (id.equals("brave")) editarClaveBrave();
                            else if (!id.equals("custom")) {
                                salve.core.web.WebSearchSettings.save(this, id, ""); mostrarBuscadoresWeb();
                            } else {
                                android.widget.EditText input = new android.widget.EditText(this);
                                input.setSingleLine(true); input.setHint("https://buscador.com/search?q={query}");
                                if (current.id.equals("custom")) input.setText(current.template);
                                AlertDialog editor = new AlertDialog.Builder(this).setTitle("Otro buscador").setView(input)
                                        .setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).create();
                                editor.setOnShowListener(v -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
                                    try {
                                        salve.core.web.WebSearchSettings.save(this, "custom", input.getText().toString().trim());
                                        editor.dismiss(); mostrarBuscadoresWeb();
                                    } catch (IllegalArgumentException invalid) { input.setError(invalid.getMessage()); }
                                })); editor.show();
                            }
                        }).setNegativeButton("Cerrar", null).show())
                .setNeutralButton("Abrir última búsqueda", (d, w) -> {
                    String url = salve.core.web.WebSearchSettings.lastUrl(this);
                    if (!salve.core.NetworkResourcePolicy.validateKnowledgeUrl(url).allowed) return;
                    new AlertDialog.Builder(this).setTitle("Ver la búsqueda")
                            .setItems(new String[]{"Mini ventana de Salve", "Navegador del móvil"}, (choice, index) -> {
                                try {
                                    if (index == 0) startActivity(new Intent(this, DeviceControlActivity.class)
                                            .putExtra(DeviceControlActivity.EXTRA_PANEL, true)
                                            .putExtra(salve.services.MobileWorkspaceService.QUERY, url));
                                    else startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                                } catch (RuntimeException missing) { Toast.makeText(this, "No pude abrir la búsqueda", Toast.LENGTH_LONG).show(); }
                            }).setNegativeButton("Cancelar", null).show();
                }).setNegativeButton("Cerrar", null).show();
    }

    /**
     * Token para que Salve abra issues con sus propuestas de código. Se pide solo el permiso de issues:
     * las pruebas, el PR y la fusión automática los hace GitHub Actions.
     */
    private void editarTokenGitHub() {
        boolean saved = salve.core.selfpr.SelfPrTokenStore.has(this);
        android.widget.LinearLayout form = new android.widget.LinearLayout(this);
        form.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density); form.setPadding(pad, pad / 2, pad, 0);
        android.widget.TextView help = new android.widget.TextView(this);
        help.setText("Con esto Salve puede proponer cambios en su propio código. Dile «abre un PR».\n\n"
                + "1. En GitHub: Settings → Developer settings → Fine-grained tokens → Generate new token.\n"
                + "2. Repository access: Only select repositories → Convert.\n"
                + "3. Permissions: Issues → Read and write. NINGÚN otro permiso.\n"
                + "4. Pega aquí el token (github_pat_…).\n\n"
                + "Salve abre una issue con su parche. GitHub Actions lo prueba, abre el PR y, si pasa la compilación "
                + "completa, lo fusiona. Para revisarlos tú antes, crea en GitHub la variable SALVE_AUTOMERGE=false. "
                + "El token se guarda cifrado y no se envía al modelo."
                + (saved ? "\n\nYa hay un token guardado. Pega otro para sustituirlo." : ""));
        android.widget.EditText input = new android.widget.EditText(this);
        input.setSingleLine(true); input.setHint("github_pat_…");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(help); form.addView(input);
        AlertDialog editor = new AlertDialog.Builder(this).setTitle("PRs de Salve (GitHub)").setView(form)
                .setPositiveButton("Guardar", null).setNegativeButton("Cerrar", null).create();
        editor.setOnShowListener(v -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            try {
                salve.core.selfpr.SelfPrTokenStore.save(this, input.getText().toString());
                input.setText("");
                Toast.makeText(this, "Token guardado. Dile a Salve «abre un PR».", Toast.LENGTH_LONG).show();
                editor.dismiss();
            } catch (RuntimeException invalid) { input.setError(invalid.getMessage()); }
        }));
        editor.show();
        if (saved) {
            android.widget.Button remove = new android.widget.Button(this);
            remove.setText("Quitar token guardado"); remove.setAllCaps(false);
            remove.setOnClickListener(v -> { salve.core.selfpr.SelfPrTokenStore.remove(this); editor.dismiss(); });
            form.addView(remove);
        }
    }

    /** La clave de Brave Search API es del dueño: se pega aquí, se cifra y nunca se muestra entera. */
    private void editarClaveBrave() {
        boolean saved = salve.core.web.WebSearchKeyStore.hasBraveKey(this);
        android.widget.LinearLayout form = new android.widget.LinearLayout(this);
        form.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density); form.setPadding(pad, pad / 2, pad, 0);
        android.widget.TextView help = new android.widget.TextView(this);
        help.setText("Búsqueda oficial, sin CAPTCHA. Crea una clave en brave.com/search/api (plan de pago por uso con "
                + "crédito mensual gratuito; pon un límite de gasto en su panel). Salve solo envía la consulta, nunca tus recuerdos."
                + (saved ? "\n\nYa hay una clave guardada. Pega otra para sustituirla." : ""));
        android.widget.EditText input = new android.widget.EditText(this);
        input.setSingleLine(true); input.setHint("Clave de la API");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(help); form.addView(input);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle("Brave Search API").setView(form)
                .setPositiveButton("Guardar y usar", null).setNegativeButton("Cancelar", null);
        if (saved) builder.setNeutralButton("Usar la guardada", (d, w) -> {
            salve.core.web.WebSearchSettings.save(this, "brave", ""); mostrarBuscadoresWeb();
        });
        AlertDialog editor = builder.create();
        editor.setOnShowListener(v -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            try {
                salve.core.web.WebSearchKeyStore.saveBraveKey(this, input.getText().toString());
                input.setText("");
                salve.core.web.WebSearchSettings.save(this, "brave", "");
                editor.dismiss(); mostrarBuscadoresWeb();
            } catch (RuntimeException invalid) { input.setError(invalid.getMessage()); }
        }));
        editor.show();
        if (saved) {
            android.widget.Button remove = new android.widget.Button(this);
            remove.setText("Quitar clave guardada"); remove.setAllCaps(false);
            remove.setOnClickListener(v -> {
                salve.core.web.WebSearchKeyStore.removeBraveKey(this);
                if (salve.core.web.WebSearchSettings.load(this, "").id.equals("brave"))
                    salve.core.web.WebSearchSettings.save(this, "auto", "");
                editor.dismiss(); mostrarBuscadoresWeb();
            });
            form.addView(remove);
        }
    }

    private void mostrarPCloud() {
        boolean connected = CloudSyncManager.isPCloudConfigured(this);
        new AlertDialog.Builder(this).setTitle("Memoria en pCloud")
                .setMessage(connected ? "Autorización guardada. Sincronización: "
                        + (CloudSyncManager.isEnabled(this) ? "activa" : "pausada") + "\n\n" + CloudSyncManager.memoryStatus(this)
                        : "Cuenta sin conectar. Primero registra en pCloud esta Redirect URI:\n"
                        + PCloudOAuth.REDIRECT_URI + "\nDespués pulsa Conectar y autoriza Salve en el navegador.")
                .setPositiveButton(connected ? "Sincronizar ahora" : "Conectar", (d, w) -> {
                    if (connected) {
                        CloudSyncManager.setEnabled(this, true);
                        Toast.makeText(this, "Recuperación y sincronización solicitadas", Toast.LENGTH_SHORT).show();
                    } else conectarPCloud();
                })
                .setNeutralButton(connected ? "Pausar" : "Cerrar", (d, w) -> {
                    if (connected) CloudSyncManager.setEnabled(this, false);
                }).setNegativeButton(connected ? "Comprobar conexión" : "Cancelar",
                        (d, w) -> { if (connected) comprobarPCloud(); }).show();
    }

    private void comprobarPCloud() {
        AlertDialog status = new AlertDialog.Builder(this).setTitle("Comprobar pCloud")
                .setMessage("Comprobando el acceso real a la cuenta…").setPositiveButton("Sincronizar", null)
                .setNegativeButton("Cerrar", null).show();
        status.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        new Thread(() -> {
            String result;
            boolean success;
            try { result = new salve.data.sync.PCloudProvider(getApplicationContext()).checkConnection(); success = true; }
            catch (Exception failure) { result = salve.data.sync.PCloudProvider.safeFailure(failure); success = false; }
            String report = result + "\n\n" + CloudSyncManager.memoryStatus(getApplicationContext());
            boolean verified = success;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !status.isShowing()) return;
                status.setMessage(report);
                status.getButton(AlertDialog.BUTTON_POSITIVE).setText(verified ? "Sincronizar" : "Volver a conectar");
                status.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                status.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    status.dismiss();
                    if (verified) CloudSyncManager.setEnabled(this, true); else conectarPCloud();
                });
            });
        }, "salve-pcloud-check").start();
    }

    private boolean autoPCloudChecked;

    /**
     * En cuanto su modelo está activo, si pCloud no está conectado, Salve abre ella misma la autorización
     * (pCloud exige un toque de Bryan en su página: es la única parte que no puede hacer sola). Lo intenta
     * como mucho dos veces por instalación y nunca si Bryan pausó la sincronización.
     */
    private void conectarPCloudSola(String status) {
        if (autoPCloudChecked || status == null || !PCLOUD_ACTIVE_PATTERN.matcher(status).find()) return;
        autoPCloudChecked = true;
        try {
            if (CloudSyncManager.isPCloudConfigured(this) || CloudSyncManager.pausedByUser(this)) return;
            long installed = getPackageManager().getPackageInfo(getPackageName(), 0).firstInstallTime;
            android.content.SharedPreferences prefs = getSharedPreferences("salve_pcloud_auto", MODE_PRIVATE);
            int attempts = prefs.getLong("install", 0L) == installed ? prefs.getInt("attempts", 0) : 0;
            if (attempts >= 2) return;
            prefs.edit().putLong("install", installed).putInt("attempts", attempts + 1).apply();
            Toast.makeText(this, "Me conecto a pCloud para recuperar mis recuerdos: autorízame en el navegador",
                    Toast.LENGTH_LONG).show();
            conectarPCloud();
        } catch (Exception ignored) { /* queda el botón manual en Recuerdos */ }
    }

    private void conectarPCloud() {
        try {
            if (pCloudOAuth != null) pCloudOAuth.cancel();
            pCloudOAuth = new PCloudOAuth();
            pCloudOAuth.start(this, PCloudOAuth.CLIENT_ID, error -> runOnUiThread(() -> {
                if (error == null) try { CloudSyncManager.setEnabled(getApplicationContext(), true, false); }
                catch (RuntimeException ignored) { /* la sincronización automática lo reintentará */ }
                if (!isFinishing() && !isDestroyed()) {
                    new AlertDialog.Builder(this).setTitle("pCloud")
                            .setMessage(error == null ? "Salve conectada. Ya está recuperando sus recuerdos y se sincronizará sola." : error)
                            .setPositiveButton("Cerrar", null).show();
                }
            }));
        } catch (Exception e) {
            new AlertDialog.Builder(this).setTitle("No se pudo iniciar pCloud")
                    .setMessage(e.getMessage()).setPositiveButton("Cerrar", null).show();
        }
    }

    private void mostrarVozSalve() {
        salve.core.voice.VoiceProfile profile = motorConversacional.getVoiceProfile();
        android.widget.LinearLayout form = new android.widget.LinearLayout(this);
        form.setOrientation(android.widget.LinearLayout.VERTICAL);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        form.setPadding(padding, padding / 2, padding, padding / 2);
        TextView explanation = new TextView(this);
        explanation.setText("Busca una voz femenina que te guste usando ‘Guardar y escuchar’. Android no indica el género de las voces: hay que comprobar su timbre al escucharlas. La selección automática prefiere español latinoamericano sin red; puedes instalar otras voces con el botón inferior.\n\n" + motorConversacional.getVoiceStatus());
        form.addView(explanation);
        android.widget.CheckBox network = new android.widget.CheckBox(this);
        network.setText("Permitir voces que envían texto al motor por Internet");
        network.setChecked(profile.allowNetwork);
        form.addView(network);
        android.widget.Spinner spinner = new android.widget.Spinner(this);
        final java.util.List<salve.core.voice.VoiceSelectionPolicy.Choice> choices = new java.util.ArrayList<>();
        Runnable updateChoices = () -> {
            choices.clear();
            choices.addAll(salve.core.voice.VoiceSelectionPolicy.available(motorConversacional.getVoiceChoices(), network.isChecked()));
            java.util.List<String> labels = new java.util.ArrayList<>();
            labels.add("Automática: español latinoamericano, sin red si está disponible");
            for (salve.core.voice.VoiceSelectionPolicy.Choice choice : choices) labels.add(choice.label());
            spinner.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
            for (int i = 0; i < choices.size(); i++) if (choices.get(i).name.equals(profile.voiceName)) spinner.setSelection(i + 1);
        };
        network.setOnCheckedChangeListener((button, checked) -> updateChoices.run());
        form.addView(spinner);
        updateChoices.run();
        TextView rateLabel = new TextView(this);
        android.widget.SeekBar rate = new android.widget.SeekBar(this);
        rate.setMax(50); rate.setProgress(Math.round((profile.rate - .75f) * 100));
        TextView pitchLabel = new TextView(this);
        android.widget.SeekBar pitch = new android.widget.SeekBar(this);
        pitch.setMax(45); pitch.setProgress(Math.round((profile.pitch - .80f) * 100));
        Runnable showValues = () -> {
            rateLabel.setText("Ritmo: " + (75 + rate.getProgress()) + "%");
            pitchLabel.setText("Tono: " + (80 + pitch.getProgress()) + "%");
        };
        android.widget.SeekBar.OnSeekBarChangeListener changed = new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar bar, int progress, boolean fromUser) { showValues.run(); }
            @Override public void onStartTrackingTouch(android.widget.SeekBar bar) { }
            @Override public void onStopTrackingTouch(android.widget.SeekBar bar) { }
        };
        rate.setOnSeekBarChangeListener(changed); pitch.setOnSeekBarChangeListener(changed); showValues.run();
        form.addView(rateLabel); form.addView(rate); form.addView(pitchLabel); form.addView(pitch);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this); scroll.addView(form);
        new AlertDialog.Builder(this).setTitle("Voz de Salve").setView(scroll)
                .setPositiveButton("Guardar y escuchar", (dialog, which) -> {
                    int index = spinner.getSelectedItemPosition() - 1;
                    String name = index >= 0 && index < choices.size() ? choices.get(index).name : "";
                    salve.core.voice.VoiceProfile value = new salve.core.voice.VoiceProfile(name,
                            .75f + rate.getProgress() / 100f, .80f + pitch.getProgress() / 100f, network.isChecked());
                    if (motorConversacional.setVoiceProfile(value)) {
                        motorConversacional.previewVoice();
                        Toast.makeText(this, motorConversacional.getVoiceStatus(), Toast.LENGTH_LONG).show();
                    } else Toast.makeText(this, "No se pudo guardar la voz.", Toast.LENGTH_LONG).show();
                }).setNeutralButton("Instalar voces", (dialog, which) -> {
                    try { startActivity(new Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)); }
                    catch (RuntimeException unavailable) { Toast.makeText(this, "Configura las voces en los ajustes de texto a voz de Android.", Toast.LENGTH_LONG).show(); }
                }).setNegativeButton("Cerrar", null).show();
    }

    private void mostrarEquipoProgramacion() {
        android.widget.LinearLayout form = new android.widget.LinearLayout(this);
        form.setOrientation(android.widget.LinearLayout.VERTICAL);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        form.setPadding(padding, padding, padding, padding);
        TextView info = new TextView(this);
        info.setText("Una autora prepara Java y una revisora propone correcciones. Máximo 3 llamadas, incluyendo fallos y alternativas. "
                + "En modo local son dos roles del mismo modelo, cargado una sola vez. Si eliges Gemini puedes configurar otro modelo revisor. "
                + "Una revisión no demuestra que el código compile.\n\nModo actual: "
                + (SalveLLM.getInstance(this).usesOwnedInference() ? "móvil o nodos propios activados, sin consultas de este equipo a Gemini." : "Gemini configurado, con alternativa local."));
        form.addView(info);
        EditText reviewer = new EditText(this);
        reviewer.setSingleLine(true); reviewer.setHint("Modelo Gemini revisor (vacío: el modelo actual)");
        reviewer.setText(motorConversacional.getReviewerModel()); form.addView(reviewer);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Equipo de programación").setView(form)
                .setPositiveButton("Guardar", null).setNegativeButton("Cerrar", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            try {
                if (motorConversacional.setReviewerModel(reviewer.getText().toString())) dialog.dismiss();
                else reviewer.setError("No se pudo guardar la configuración.");
            } catch (IllegalArgumentException invalid) { reviewer.setError(invalid.getMessage()); }
        }));
        dialog.show();
    }

    private void mostrarDescargaModeloPrincipal() {
        final ModelCatalog.Entry entry;
        try {
            entry = loadModelCatalog().selectDownload(java.util.EnumSet.of(ModelCatalog.Capability.TEXT), null);
            if (entry == null) throw new IllegalArgumentException("No hay un modelo de texto en el catálogo");
        } catch (Exception error) {
            new AlertDialog.Builder(this).setTitle("Catálogo de modelos")
                    .setMessage("No se pudo validar el catálogo de descarga.").setPositiveButton("Cerrar", null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle(entry.name + " para Salve")
                .setMessage(String.format(java.util.Locale.getDefault(), "Descarga de %.2f GB desde Hugging Face. ", entry.sizeBytes / 1_000_000_000.0)
                        + "El modelo se guarda aparte de la aplicación. Podrás pausarlo y reanudarlo; "
                        + "se activará después de verificar el archivo y probar una respuesta. "
                        + "Es el único modelo que descarga Salve (los Dolphin de 6,9 GB se retiraron). Entiende texto y fotos; "
                        + "Salve comprueba la RAM antes de descargar y al cargar. Los archivos existentes se verifican y reutilizan."
                        + "\n\n" + SalveLLM.getInstance(this).getMemoryDescription())
                .setPositiveButton("Descargar por Wi-Fi", (d, which) -> iniciarDescargaModelos())
                .setNeutralButton("Usar datos móviles", (d, which) -> {
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean(salve.core.LocalModelPolicy.DOWNLOAD_VERSION_KEY, true).apply();
                    modelDownloadViewModel.startDownload(true);
                })
                .setNegativeButton("Cerrar", null).show();
    }

    private ModelCatalog loadModelCatalog() throws java.io.IOException {
        return ModelCatalog.read(getAssets().open("config/models.json"));
    }

    private void mostrarRegistroModelos() {
        String report;
        try {
            ModelCatalog catalog = loadModelCatalog();
            ModelCatalog.RuntimeSnapshot snapshot = SalveLLM.getInstance(this).getModelSnapshot();
            Map<String, Set<ModelCatalog.Capability>> verified = new java.util.HashMap<>();
            StringBuilder description = new StringBuilder();
            description.append(SalveLLM.getInstance(this).getDiagnosticDescription()).append("\n\n");
            for (ModelCatalog.Entry entry : catalog.getEntries()) {
                File artifact = new File(ModelStore.dir(this), entry.filename);
                if (artifact.getAbsolutePath().equals(snapshot.path)) verified.put(entry.id, snapshot.verifiedCapabilities);
                description.append(entry.name).append("\nRevisión: ").append(entry.revision)
                        .append("\nArchivo: ").append(artifact.isFile() && artifact.length() == entry.sizeBytes
                                ? "presente; la presencia no prueba inferencia" : "no instalado o incompleto")
                        .append("\nCapacidades declaradas: texto").append(entry.supportsVision ? ", visión" : "")
                        .append("\nProveedor: ").append(entry.provider == null ? "desconocido" : entry.provider)
                        .append("\nContexto: ").append(entry.contextTokens == null ? "desconocido" : entry.contextTokens)
                        .append("\nLicencia declarada: ").append(entry.license == null ? "desconocida" : entry.license)
                        .append("\nRAM/VRAM y rendimiento: sin mediciones de Salve en este registro.\n\n");
            }
            for (ModelCatalog.Capability capability : ModelCatalog.Capability.values()) {
                ModelCatalog.Entry selected = catalog.selectReady(java.util.EnumSet.of(capability), verified, null);
                description.append(capability == ModelCatalog.Capability.TEXT ? "Selección para texto: " : "Selección para visión: ")
                        .append(selected == null ? "ningún modelo del catálogo verificado en esta sesión" : selected.name).append(".\n");
            }
            description.append("Los modelos importados y Gemini conservan su configuración separada.");
            report = description.toString();
        } catch (Exception error) { report = "No se pudo validar el catálogo de modelos."; }
        new AlertDialog.Builder(this).setTitle("Registro de modelos locales").setMessage(report)
                .setPositiveButton("Cerrar", null).show();
    }

    private void configurarGemini() {
        GeminiService service = GeminiService.getInstance(this);
        android.widget.LinearLayout form = new android.widget.LinearLayout(this);
        form.setOrientation(android.widget.LinearLayout.VERTICAL);
        int padding = Math.round(20 * getResources().getDisplayMetrics().density);
        form.setPadding(padding, 0, padding, 0);
        TextView info = new TextView(this);
        info.setText("Gemini procesa en Google el texto y las fotos que envíes. Su uso puede consumir cuota de tu cuenta.");
        EditText key = new EditText(this);
        key.setHint("Clave API de Google AI Studio");
        key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        key.setText(service.getApiKey());
        EditText model = new EditText(this);
        model.setHint("Identificador del modelo");
        model.setSingleLine(true);
        model.setText(service.getModelName());
        form.addView(info); form.addView(key); form.addView(model);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Configurar Gemini")
                .setView(form).setPositiveButton("Guardar", null)
                .setNeutralButton("Desactivar", (d, which) -> service.setApiKey(""))
                .setNegativeButton("Cancelar", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                service.configure(key.getText().toString(), model.getText().toString());
                Toast.makeText(this, "Configuración guardada. Usa Probar Gemini para verificarla.", Toast.LENGTH_LONG).show();
                dialog.dismiss();
            } catch (IllegalArgumentException e) { model.setError(e.getMessage()); }
        }));
        dialog.show();
    }

    private void importarModeloLocal(Uri uri) {
        AlertDialog status = new AlertDialog.Builder(this).setTitle("Modelo local")
                .setMessage("Copiando el archivo seleccionado…").setPositiveButton("Cerrar", null).show();
        inferenceChecks.execute(() -> {
            File imported = null;
            File staging = null;
            boolean stored = false;
            String report;
            try {
                String name = null;
                try (android.database.Cursor cursor = getContentResolver().query(uri,
                        new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
                }
                String safeName = salve.core.LocalModelImportName.forDisplayName(
                        name, java.util.UUID.randomUUID());
                // A .partial file must not appear in the model scanner if Android stops mid-copy.
                staging = File.createTempFile("importing-", ".partial", getModelsRoot());
                try (InputStream source = getContentResolver().openInputStream(uri);
                     FileOutputStream target = new FileOutputStream(staging)) {
                    if (source == null) throw new java.io.IOException("No se pudo leer el archivo");
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = source.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                        target.write(buffer, 0, count);
                    }
                }
                if (staging.length() == 0) throw new java.io.IOException("Archivo vacío");
                File complete = new File(getModelsRoot(), safeName);
                if (!staging.renameTo(complete)) throw new java.io.IOException("No se pudo completar la importación");
                imported = complete;
                staging = null;
                SalveLLM engine = SalveLLM.getInstance(getApplicationContext());
                ModelResult activation = engine.activateDownloadedModel(imported.getAbsolutePath(), false,
                        () -> Thread.currentThread().isInterrupted());
                stored = activation.isSuccess();
                report = stored
                        ? engine.getStatusDescription() + ". Respuesta comprobada en " + activation.getLatencyMillis() + " ms."
                        : "No se activó el archivo importado: " + activation.getError();
            } catch (IllegalArgumentException e) { report = e.getMessage(); }
            catch (Exception e) { report = "No se pudo importar el modelo. Revisa el archivo y el espacio disponible."; }
            finally {
                if (staging != null) staging.delete();
                if (!stored && imported != null) imported.delete();
            }
            final String message = report;
            runOnUiThread(() -> { if (!isFinishing() && !isDestroyed() && status.isShowing()) status.setMessage(message); });
        });
    }

    private void probarModelo(boolean local) {
        AlertDialog status = new AlertDialog.Builder(this).setTitle(local ? "Prueba local" : "Prueba Gemini")
                .setMessage("Solicitando una respuesta al modelo…").setPositiveButton("Cerrar", null).show();
        inferenceChecks.execute(() -> {
            ModelResult result;
            try {
                String prompt = "Responde con un saludo breve en español.";
                if (local) {
                    SalveLLM engine = SalveLLM.getInstance(getApplicationContext());
                    engine.forceReloadModel();
                    result = engine.generateLocalResult(prompt, SalveLLM.Role.CONVERSACIONAL, null);
                } else {
                    result = GeminiService.getInstance(getApplicationContext()).generateResultSync(prompt, null);
                }
            } catch (RuntimeException e) {
                result = ModelResult.failure(ModelResult.Status.ERROR, "No se pudo ejecutar la prueba", 0L);
            }
            String response = result.isSuccess()
                    ? "El modelo devolvió texto en " + result.getLatencyMillis() + " ms:\n\n" + result.getText()
                    : "No se verificó la inferencia: " + result.getStatus() + "\n" + result.getError();
            String report = response + (local ? "\n\n" + SalveLLM.getInstance(getApplicationContext()).getDiagnosticDescription() : "");
            runOnUiThread(() -> { if (!isFinishing() && !isDestroyed() && status.isShowing()) status.setMessage(report); });
        });
    }

    private void mostrarAdjuntosChat() {
        new AlertDialog.Builder(this).setTitle("Adjuntar al chat")
                .setItems(new String[]{"Foto de la galería", "Tomar foto", "Fotos guardadas", "Darle un documento para leer (PDF o texto)",
                        "Crear un PDF"}, (d, which) -> {
                    if (which == 2) { mostrarFotosGuardadas(); return; }
                    if (which == 3) { documentPicker.launch(new String[]{"application/pdf", "text/plain", "text/markdown"}); return; }
                    if (which == 4) { mostrarMenuPdf(); return; }
                    visualQuestion = inputChat.getText().toString().trim();
                    visualLocalOnly = SalveLLM.getInstance(this).usesOwnedInference();
                    if (which == 0) chatPhotoPicker.launch(new String[]{"image/*"});
                    else solicitarFotoAnalisis();
                }).setNegativeButton("Cancelar", null).show();
    }

    private void solicitarFotoAnalisis() {
        visualQuestion = inputChat.getText().toString().trim();
        visualLocalOnly = SalveLLM.getInstance(this).usesOwnedInference();
        if (hasCameraPermission()) launchAnalysisCamera();
        else photoPermissionLauncher.launch(Manifest.permission.CAMERA);
    }

    private void launchAnalysisCamera() {
        try { photoAnalysisLauncher.launch(null); }
        catch (android.content.ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "No se pudo abrir una aplicación de cámara.", Toast.LENGTH_LONG).show();
        }
    }

    private LinearLayout photoForm() {
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        form.setPadding(padding, padding, padding, padding); return form;
    }

    private EditText photoField(LinearLayout form, String hint, String value) {
        EditText field = new EditText(this); field.setHint(hint); field.setText(value);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        form.addView(field); return field;
    }

    private void mostrarFotoParaEnviar(Bitmap photo, String question, boolean localOnly) {
        LinearLayout form = photoForm();
        android.widget.ImageView preview = new android.widget.ImageView(this);
        preview.setImageBitmap(photo); preview.setAdjustViewBounds(true);
        preview.setMaxHeight((int) (180 * getResources().getDisplayMetrics().density));
        preview.setContentDescription("Foto que enviarás con tu mensaje"); form.addView(preview);
        // Qué tipo de foto es: los datos de persona solo tienen sentido con personas.
        android.widget.RadioGroup kind = new android.widget.RadioGroup(this);
        kind.setOrientation(android.widget.RadioGroup.HORIZONTAL);
        String[] kinds = {"Cosas o un sitio", "Personas", "Otra"};
        for (int i = 0; i < kinds.length; i++) {
            android.widget.RadioButton b = new android.widget.RadioButton(this);
            b.setId(android.view.View.generateViewId()); b.setText(kinds[i]); b.setTag(i);
            kind.addView(b);
            if (i == 0) kind.check(b.getId());
        }
        form.addView(kind);
        EditText message = photoField(form, "Pregunta o contexto de la foto", question == null ? "" : question);
        EditText objects = photoField(form, "Qué hay (opcional): libro, tijeras, reloj…", "");
        EditText name = photoField(form, "Nombre de la persona (opcional)", "");
        EditText relation = photoField(form, "Relación contigo: yo, mi hermano…", "");
        EditText position = photoField(form, "Quién es: única persona, izquierda…", "");
        java.util.function.IntSupplier selected = () -> {
            android.view.View v = kind.findViewById(kind.getCheckedRadioButtonId());
            return v == null ? 0 : (Integer) v.getTag();
        };
        Runnable showFields = () -> {
            int k = selected.getAsInt();
            objects.setVisibility(k == 0 ? android.view.View.VISIBLE : android.view.View.GONE);
            int person = k == 1 ? android.view.View.VISIBLE : android.view.View.GONE;
            name.setVisibility(person); relation.setVisibility(person); position.setVisibility(person);
        };
        kind.setOnCheckedChangeListener((g, id) -> showFields.run());
        showFields.run();
        TextView info = new TextView(this);
        boolean canAnalyze = !localOnly || SalveLLM.getInstance(this).supportsVision();
        info.setText((localOnly
                ? (canAnalyze ? "La imagen se analizará en el móvil. " : "Dolphin conserva la foto y los datos que indiques, pero no puede analizar sus píxeles. ")
                : "Se enviará la foto y el mensaje a Gemini (Google) para analizarlos. ")
                + "Con cosas o un sitio, separo cada objeto y dónde está; con personas, el nombre lo confirmas tú "
                + "(escribe «yo» en relación para asociarla a tu perfil). "
                + "La foto quedará en el chat y en tus recuerdos. "
                + (CloudSyncManager.isEnabled(this) ? "También se copiará a pCloud porque la sincronización está activa." : "La sincronización con pCloud está desactivada."));
        form.addView(info);
        final boolean[] transferred = {false};
        android.widget.ScrollView scroll = new android.widget.ScrollView(this); scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Foto y mensaje").setView(scroll)
                .setPositiveButton("Enviar", null).setNegativeButton("Cancelar", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (motorConversacional == null || isDestroyed()) return;
            int k = selected.getAsInt();
            boolean people = k == 1;
            if (people && !name.getText().toString().trim().isEmpty() && position.getText().toString().trim().isEmpty()) {
                position.setError("Indica qué persona estás identificando"); return;
            }
            transferred[0] = true;
            motorConversacional.procesarImagen(message.getText().toString(), photo, localOnly,
                    people ? name.getText().toString() : "", people ? relation.getText().toString() : "",
                    people ? position.getText().toString() : "", k == 0 ? objects.getText().toString() : "", k != 2);
            if (inputChat.getText().toString().trim().equals(question == null ? "" : question)) inputChat.setText("");
            dialog.dismiss();
        }));
        dialog.setOnDismissListener(d -> { preview.setImageDrawable(null); if (!transferred[0]) photo.recycle(); });
        dialog.show();
    }

    private void mostrarFotosGuardadas() {
        salve.data.sync.CloudAutoSync.kick(getApplicationContext(), "fotos guardadas");
        inferenceChecks.execute(() -> {
            java.util.List<salve.core.visual.VisualMemoryRecord> photos = new salve.core.visual.VisualMemoryRepository(this).store.list();
            String[] labels = new String[photos.size()];
            for (int i = 0; i < photos.size(); i++) labels[i] = photos.get(i).label();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                AlertDialog.Builder picker = new AlertDialog.Builder(this).setTitle("Elegir foto para el chat");
                if (photos.isEmpty()) picker.setMessage("Todavía no hay fotos guardadas en este móvil.");
                else picker.setItems(labels, (d, which) -> motorConversacional.seleccionarFotoGuardada(photos.get(which).id));
                picker.setNeutralButton("Recuperar de pCloud", (d, which) -> restaurarFotosPCloud())
                        .setNegativeButton("Cerrar", null).show();
            });
        });
    }

    private void restaurarFotosPCloud() {
        if (!CloudSyncManager.isPCloudConfigured(this) || !CloudSyncManager.isEnabled(this)) {
            Toast.makeText(this, "Conecta pCloud y activa la sincronización en IA y cámara → Nube pCloud.", Toast.LENGTH_LONG).show();
            return;
        }
        AlertDialog progress = new AlertDialog.Builder(this).setTitle("Recuperar fotos")
                .setMessage("Recuperando recuerdos y fotos de pCloud, desde los más antiguos…")
                .setPositiveButton("Cerrar", null).show();
        inferenceChecks.execute(() -> {
            salve.core.visual.VisualMemoryRepository archive = new salve.core.visual.VisualMemoryRepository(this);
            int before = archive.store.list().size();
            CloudSyncManager.restoreEvents(this, 200);
            SyncWorker.enqueueWhenOnline(this);
            int after = archive.store.list().size();
            if (after > 0) salve.core.GrafoRecuerdos.generarVisual(getApplicationContext());
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                progress.dismiss();
                new AlertDialog.Builder(this).setTitle("Fotos disponibles: " + after)
                        .setMessage("Fotos añadidas: " + Math.max(0, after - before)
                                + ". " + CloudSyncManager.memoryStatus(this))
                        .setPositiveButton("Ver fotos", (d, which) -> mostrarFotosGuardadas())
                        .setNegativeButton("Cerrar", null).show();
            });
        });
    }

    private void mostrarIdentidadFoto(salve.core.visual.VisualMemoryRecord record) {
        LinearLayout form = photoForm();
        android.widget.ImageView preview = new android.widget.ImageView(this);
        preview.setImageURI(Uri.fromFile(new salve.core.visual.VisualMemoryRepository(this).store.imageFile(record.id)));
        preview.setAdjustViewBounds(true); preview.setMaxHeight((int) (180 * getResources().getDisplayMetrics().density));
        preview.setContentDescription("Foto seleccionada para identificar a una persona"); form.addView(preview);
        TextView info = new TextView(this);
        info.setText("Identifica una persona de esta foto. Usa el mismo nombre completo para vincular sus fotos; "
                + "distingue a personas que se llamen igual. Esta etiqueta es tu declaración, no reconocimiento facial."); form.addView(info);
        EditText name = photoField(form, "Nombre confirmado (vacío: quitar identidad)", record.personName);
        EditText relation = photoField(form, "Relación contigo: yo, mi hermano…", record.relationship);
        EditText position = photoField(form, "Quién es en la foto: única persona, izquierda…", record.position);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this); scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Identificar persona").setView(scroll)
                .setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!name.getText().toString().trim().isEmpty() && position.getText().toString().trim().isEmpty()) {
                position.setError("Indica qué persona estás identificando"); return;
            }
            motorConversacional.identificarFoto(record.id, name.getText().toString(), relation.getText().toString(), position.getText().toString());
            dialog.dismiss();
        }));
        dialog.show();
    }

    // ===================== NUBE: MÓDULO =========================
    private void guardarEventoNube(String tipo, String contenido, Integer emocion) {
        if (!CloudSyncManager.isEnabled(getApplicationContext())) {
            Log.d("Salve/Nube", "Sincronización omitida: falta consentimiento explícito.");
            return;
        }
        try {
            JSONObject obj = new JSONObject();
            obj.put("type", tipo);
            if (contenido != null) obj.put("content", contenido);
            if (emocion != null) obj.put("emotion", emocion);
            obj.put("time_ms", System.currentTimeMillis());

            CloudSyncManager.enqueue(getApplicationContext(), obj.toString());
            SyncWorker.enqueueWhenOnline(getApplicationContext());
        } catch (Exception e) {
            Log.e("Salve/Nube", "Error creando/encolando JSON", e);
        }
    }

    // ===================== HELPERS PDF/IMAGEN =========================
    private Bitmap cargarBitmapSeguro(Uri uri) throws Exception {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(getContentResolver(), uri),
                    (decoder, info, source) -> {
                        int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                        float scale = Math.min(1f, 1600f / Math.max(width, height));
                        decoder.setTargetSize(Math.max(1, (int) (width * scale)), Math.max(1, (int) (height * scale)));
                        decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
        int sample = 1;
        while (maxDim / sample > 2000) sample *= 2;
        BitmapFactory.Options real = new BitmapFactory.Options();
        real.inSampleSize = sample;
        try (InputStream in2 = getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in2, null, real);
        }
    }

    private void compartirPdf(File pdfFile) {
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", pdfFile);
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("application/pdf");
        share.putExtra(Intent.EXTRA_STREAM, uri);
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Compartir PDF"));
    }

    // ===================== MODELOS LLM: DESCARGA + DESCOMPRESIÓN =========================

    /** Recorre dir y subcarpetas buscando ficheros .zip */
    private static void scanZipFiles(File dir, List<File> out) {
        if (dir == null || !dir.exists()) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f.isDirectory()) {
                scanZipFiles(f, out);
            } else if (f.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                out.add(f);
            }
        }
    }

    /**
     * Prepara TODOS los modelos que ya están como .zip en cualquier raíz conocida
     * (interno, Android/data/.../files/models, etc.), sin descargar nada.
     * Llama a ModelStore.ensureModelFolder(...) para cada uno y muestra progreso en consola.
     */
    private void prepararDesdeZipsExistentes() {
        List<File> zips = new ArrayList<>();

        for (File root : getModelRoots()) {
            if (root != null && root.exists()) {
                scanZipFiles(root, zips);
            }
        }

        if (zips.isEmpty()) {
            ModelConsoleOverlay.log("No hay zips locales que preparar.");
            return;
        }

        ModelConsoleOverlay.show();
        ModelConsoleOverlay.log("Encontrados " + zips.size() + " zips locales. Preparando modelos…");

        for (File zip : zips) {
            String id = zip.getName();
            int dot = id.lastIndexOf('.');
            if (dot > 0) id = id.substring(0, dot);   // nombre sin .zip

            ModelConsoleOverlay.log("Preparando " + id + " desde " + zip.getName());
            try {
                ModelStore.ensureModelFolder(this, zip, id);
            } catch (Exception e) {
                Log.e("SalveDL", "Error preparando " + id + " desde zip " + zip.getAbsolutePath(), e);
                ModelConsoleOverlay.log("✖ Error preparando " + id + ": " + e.getMessage());
            }
        }
    }

    /** ▶️ Descarga automática de modelos usando precheck + descarga asíncrona + consola visual */
    private void iniciarDescargaModelos() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean(salve.core.LocalModelPolicy.DOWNLOAD_VERSION_KEY, true).apply();
        // WorkManager waits for an unmetered network and retains .part files if the network is lost.
        modelDownloadViewModel.startDownload();
    }

    /** Devuelve "Wi-Fi", "Datos móviles", "otra" o null si no hay red */
    @SuppressLint("MissingPermission")
    private String describirConexion() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return null;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network n = cm.getActiveNetwork();
                if (n == null) return null;
                NetworkCapabilities c = cm.getNetworkCapabilities(n);
                if (c == null) return null;
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "Datos móviles";
                return "otra";
            } else {
                @SuppressWarnings("deprecation")
                NetworkInfo ni = cm.getActiveNetworkInfo();
                if (ni != null && ni.isConnected()) return ni.getTypeName();
            }
        } catch (Exception ignored) {}
        return null;
    }
}
