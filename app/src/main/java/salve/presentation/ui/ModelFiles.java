package salve.presentation.ui;

import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Locale;

/** Utilidades de archivos de modelos (buscar, medir, copiar, mover, borrar), sacadas de MainActivity. */
final class ModelFiles {
    private ModelFiles() { }

    static long folderSize(File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        long total = 0L;
        File[] list = f.listFiles();
        if (list != null) for (File c : list) total += folderSize(c);
        return total;
    }
    /** Devuelve true si en 'dir' existe al menos 1 .gguf (en la carpeta o subcarpetas). */
    static boolean containsGguf(File dir) {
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
    static String humanGB(long bytes) {
        double gb = bytes / 1024.0 / 1024.0 / 1024.0;
        return String.format(Locale.US, "%.2f GB", gb);
    }
    /** Requiere mlc-chat-config.json para considerarlo modelo válido. */
    static boolean hasMlcConfig(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        File cfg = new File(dir, "mlc-chat-config.json");
        return cfg.exists();
    }
    /** Devuelve true si esta carpeta parece ser un modelo MLC (Phi, Qwen, etc.). */
    static boolean looksLikeModelDir(File dir) {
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
    static long modelSize(File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        return folderSize(f);
    }
    /**
     * Recorre recursivamente 'dir' y añade todos los modelos encontrados:
     * - Carpetas que parezcan modelos MLC (looksLikeModelDir)
     * - Archivos .gguf, .litertlm, .task
     * USA UN LÍMITE DE PROFUNDIDAD PARA EVITAR CRASHES
     */
    static void scanGguf(File dir, List<File> out, int depth) {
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
    /** Devuelve el tamaño total de todos los modelos de la lista. */
    static long totalSize(List<File> files) {
        long t = 0L;
        for (File f : files) t += modelSize(f);
        return t;
    }

    static void copyFile(File src, File dst) throws Exception {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
        }
    }

    static void copyDir(File src, File dst) throws Exception {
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

    static boolean moveFileWithFallback(File src, File dst) {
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

    static boolean moveDirWithFallback(File src, File dst) {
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

    static void deleteDirRecursive(File dir) {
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
    /** Recorre dir y subcarpetas buscando ficheros .zip */
    static void scanZipFiles(File dir, List<File> out) {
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
}
