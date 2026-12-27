package salve.sketch;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashSet;
import java.util.Set;

/** Deterministic explanation of the exact scene; no model call and no inferred history. */
public final class SketchExecutionNote {
    private SketchExecutionNote() { }
    public static String fingerprint(SketchScene scene) {
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            hash.update(scene.key.getBytes(StandardCharsets.UTF_8));
            for (float[] stroke : scene.strokes) {
                put(hash, stroke.length);
                for (float value : stroke) put(hash, Float.floatToIntBits(value));
            }
            StringBuilder out = new StringBuilder();
            for (byte b : hash.digest()) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    private static void put(MessageDigest hash, int value) {
        hash.update((byte) (value >>> 24)); hash.update((byte) (value >>> 16));
        hash.update((byte) (value >>> 8)); hash.update((byte) value);
    }
    public static final class Report {
        public final String full, narration;
        Report(String full, String narration) { this.full = full; this.narration = narration; }
    }

    public static String describe(SketchScene scene, SketchJournal journal) {
        return report(scene, journal).full;
    }

    public static Report report(SketchScene scene, SketchJournal journal) {
        SketchJournal.Attempt attempt = scene.motifs.size() == 1 ? journal.latest(scene.title) : null;
        boolean linked = attempt != null && fingerprint(scene).equals(attempt.drawingFingerprint);
        StringBuilder out = new StringBuilder("Dibujo de «").append(scene.title).append("».\n\n");
        if (linked && attempt.how != null) {
            out.append("Preparación registrada para esta versión:\n").append(attempt.how);
            if (attempt.referenceUrl != null && !attempt.referenceUrl.isEmpty()) out.append("\nReferencia: ").append(attempt.referenceUrl);
            if (attempt.selfCheck != null && !attempt.selfCheck.isEmpty())
                out.append("\n\nValoración del modelo (puede equivocarse):\n").append(attempt.selfCheck);
        } else {
            Set<String> origins = new LinkedHashSet<>();
            for (SketchLibrary.Motif motif : scene.motifs) {
                switch (motif.source) {
                    case "web": origins.add("contornos de una referencia de internet"); break;
                    case "photo": origins.add("contornos de una foto proporcionada"); break;
                    case "hand": origins.add("trazos de un dibujo proporcionado a mano"); break;
                    case "model": origins.add("composición de formas generadas por el modelo"); break;
                    default: origins.add("trazos del repertorio incluido en la aplicación"); break;
                }
            }
            out.append("Procedencia guardada: ").append(String.join("; ", origins))
                    .append(". No tengo una nota de ejecución vinculada a esta versión exacta.");
        }
        int points = 0; for (float[] stroke : scene.strokes) points += stroke.length / 2;
        String full = out.append("\n\nRepresentación: ").append(scene.strokes.size()).append(" líneas, ").append(points)
                .append(" puntos. El visor anima los trazos mediante Fourier (círculos giratorios). La procedencia de la forma está indicada arriba.")
                .append("\nPuedes revisar las operaciones y notas de esta tarea en Registro de ejecución.").toString();
        return new Report(full, linked ? webNarration(scene.title, attempt) : null);
    }

    /** Only the structured, version-linked successful reference record can supply a brief narration. */
    static String webNarration(String title, SketchJournal.Attempt attempt) {
        if (attempt == null || !"web".equals(attempt.source) || attempt.how == null
                || attempt.reference == null || attempt.reference.isEmpty()
                || attempt.selfCheck == null || attempt.selfCheck.trim().isEmpty()
                || !attempt.how.startsWith("Google Imágenes: ")) return null;
        String how = attempt.how;
        // If a task-level error/abstention is recorded, keep the full speech rather than guessing its importance.
        String lower = how.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("no se guardó") || lower.contains("no guardé") || lower.contains("cancelad")
                || lower.contains("pausad") || lower.contains("rechazad") || lower.contains("no pude comprobar")
                || lower.contains("error de ejecución")) return null;
        java.util.regex.Matcher counts = java.util.regex.Pattern.compile(
                "(?m)^Analicé (\\d+) imágenes; (\\d+) no pudieron procesarse\\. Elegí «"
                        + java.util.regex.Pattern.quote(attempt.reference) + "» de [^\\n]+ y tracé sus contornos:").matcher(how);
        if (!counts.find()) return null;
        StringBuilder speech = new StringBuilder("Dibujo de «").append(title)
                .append("». El registro de esta versión indica que sus contornos proceden de una referencia de internet, «")
                .append(attempt.reference).append("». ");
        if (how.startsWith("Google Imágenes: 0 candidatas"))
            speech.append("Google Imágenes no aportó candidatas; se consultaron otras fuentes. ");
        if ("1".equals(counts.group(2))) speech.append("Una imagen no pudo procesarse. ");
        else if (!"0".equals(counts.group(2)))
            speech.append(counts.group(2)).append(" imágenes no pudieron procesarse. ");
        if (how.contains("consulta fallida")) speech.append("Al menos una consulta falló. ");
        if (how.contains("El suavizado no produjo suficientes líneas")
                || how.contains("el suavizado y el ajuste Bézier no dieron suficientes líneas"))
            speech.append("No se pudieron aplicar todos los ajustes; se conservaron los contornos originales. ");
        else if (how.contains("no usé el ajuste Bézier")) speech.append("No se aplicó el ajuste de curvas. ");
        speech.append("Valoración del modelo, que puede equivocarse: ").append(attempt.selfCheck)
                .append(" No confirma que se haya creado una versión nueva ni que corresponda a lo que pediste. ")
                .append("Los detalles de las consultas, sus fallos y los trazos están completos en el chat y en el registro.");
        return speech.toString();
    }
}
