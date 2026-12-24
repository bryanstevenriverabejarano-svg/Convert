package salve.core.selfpr;

import android.content.Context;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.File;
import java.util.List;

/** Legacy counts never establish installation or attribution. Controlled observations require artifact, model,
 * adapter, fixture and runtime identity; no automatic verdict or rollback is produced. */
public final class SelfVerification {
    /** Origen de un cambio de pesos (adaptador LoRA) en el linaje: ya está instalado cuando se anota. */
    public static final String ADAPTER = "adaptador";

    private SelfVerification() { }

    public static File verdictsFile(Context context) {
        return new File(new File(context.getFilesDir(), "selfpr"), "veredictos.jsonl");
    }
    public static File lineageFile(Context context) {
        return new File(new File(context.getFilesDir(), "selfpr"), "linaje.jsonl");
    }
    /** Cuándo se instaló la versión que está corriendo; 0 si Android no lo dice. */
    public static long appUpdatedAt(Context context) {
        try { return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime; }
        catch (Exception unknown) { return 0L; }
    }

    /** Su último cambio, si la app se actualizó después de proponerlo y aún no tiene veredicto; si no, null. */
    public static JsonObject pending(List<JsonObject> lineage, List<JsonObject> verdicts, long appUpdatedAt) {
        // A timestamp cannot prove installation of a particular reviewed commit or adapter.
        // Old records lack an independently verified installed artifact; never auto-attribute.
        return null;
    }

    /** El veredicto de un cambio con el examen recién hecho; null si falta alguna de las dos medidas. */
    public static JsonObject verdict(JsonObject change, int failuresNow, long now) {
        return verdict(change, failuresNow, -1, now);
    }

    /** {@code casesNow}: casos del examen recién hecho; si el examen cambió de tamaño desde la propuesta, no se compara. */
    public static JsonObject verdict(JsonObject change, int failuresNow, int casesNow, long now) {
        // The legacy entry point receives only aggregate counts, not artifact/model/case identity.
        return null;
    }

    /** Comparable exam observations, not proof of causal attribution to a patch. */
    public static String compareReceipts(JsonObject before, JsonObject after, String expectedArtifact, String installedArtifact) {
        if (!hash(expectedArtifact) || !expectedArtifact.equals(installedArtifact) || before == null || after == null)
            return "no_comparable";
        if (!expectedArtifact.equals(text(after,"artifact_sha256")) || !hash(text(before,"artifact_sha256")))
            return "no_comparable";
        for (String key : new String[]{"fixture_sha256","model_sha256","adapter_sha256","runtime_signature"}) {
            String a=text(before,key), b=text(after,key);
            if (a.isEmpty() || !a.equals(b)) return "no_comparable";
            if (!"runtime_signature".equals(key) && !"none".equals(a) && !hash(a)) return "no_comparable";
        }
        if (!hash(text(before,"fixture_sha256")) || !hash(text(before,"model_sha256"))) return "no_comparable";
        java.util.Set<String> beforeIds=caseIds(before), afterIds=caseIds(after);
        if (beforeIds==null || afterIds==null || !beforeIds.equals(afterIds) || text(before,"run_id").equals(text(after,"run_id"))
                || !text(before,"exam_version").equals(text(after,"exam_version"))) return "no_comparable";
        int a=SelfLineage.failedCases(before), b=SelfLineage.failedCases(after);
        if (a<0 || b<0) return "no_comparable";
        return b<a ? "menos_fallos" : b>a ? "mas_fallos" : "mismos_fallos";
    }
    private static java.util.Set<String> caseIds(JsonObject receipt) {
        try {
            if (!receipt.get("complete").getAsBoolean() || text(receipt,"run_id").isEmpty()
                    || receipt.get("exam_version").getAsInt()<=0) return null;
            int total=SelfLineage.totalCases(receipt);
            if (total<=0 || total!=receipt.get("case_count").getAsInt()) return null;
            java.util.Set<String> ids=new java.util.HashSet<>();
            for (JsonElement element:receipt.getAsJsonArray("cases")) {
                String id=text(element.getAsJsonObject(),"id");
                if (id.isEmpty() || !ids.add(id)) return null;
            }
            return ids;
        } catch(RuntimeException invalid) { return null; }
    }
    private static boolean hash(String s) { return s!=null && s.matches("[0-9a-f]{64}"); }

    public static String sentence(JsonObject verdict) {
        return verdict == null ? "" : "Veredicto histórico sin vínculo comprobado con el artefacto instalado. No acredita una mejora ni autoriza revertir código.";
    }

    public static String pendingNotice(JsonObject change) {
        return change == null ? "" : "Cambio histórico sin comprobar; falta identificar el artefacto instalado y comparar exámenes equivalentes.";
    }

    /** Lo que hay que decir ahora mismo sobre la comprobación de sus cambios; "" si nada. */
    public static String state(Context context) {
        List<JsonObject> lineage=SelfLineage.read(lineageFile(context),5);
        return lineage.isEmpty() ? "" : pendingNotice(lineage.get(lineage.size()-1));
    }

    /** Tras un examen: si había un cambio sin comprobar, guarda su veredicto y devuelve la frase; si no, "". */
    public static String afterExam(Context context, int failuresNow, long now) {
        return afterExam(context, failuresNow, -1, now);
    }

    public static String afterExam(Context context, int failuresNow, int casesNow, long now) {
        File file = verdictsFile(context);
        JsonObject waiting = pending(SelfLineage.read(lineageFile(context), 5), SelfLineage.read(file, 50), appUpdatedAt(context));
        JsonObject verdict = verdict(waiting, failuresNow, casesNow, now);
        if (verdict == null) return "";
        try { SelfLineage.append(file, verdict); }
        catch (java.io.IOException unsaved) { return ""; }
        return sentence(verdict);
    }

    private static String text(JsonObject e, String key) {
        JsonElement v = e.get(key);
        return v == null || !v.isJsonPrimitive() ? "" : v.getAsString();
    }
}
