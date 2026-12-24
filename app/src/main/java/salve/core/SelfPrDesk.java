package salve.core;

import android.util.Log;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;
import salve.core.evaluation.SleepImprovementRuntime;
import salve.core.selfpr.GitHubSelfPr;
import salve.core.selfpr.SelfPatch;
import salve.core.selfpr.SelfPrTokenStore;

/**
 * «Abre un PR»: Salve elige un fallo repetido de su último examen, lee el archivo responsable tal cual
 * está en GitHub, prepara un borrador local no ejecutado y pendiente de revisión humana.
 */
final class SelfPrDesk {
    private static final String TAG = "Salve/SelfPr";
    private static final int ATTEMPTS = 2;
    private final MotorConversacional motor;

    SelfPrDesk(MotorConversacional motor) { this.motor = motor; }

    static boolean isCommand(String input) { return salve.core.selfpr.SelfPrCommands.isCommand(input); }

    static boolean isStatusCommand(String input) { return salve.core.selfpr.SelfPrCommands.isStatusCommand(input); }

    /** {@code entrada}: la frase de Bryan; si trae un objetivo («abre un PR para que…») el cambio es dirigido. */
    String run(String entrada) { return runRequested(entrada); }

    private String runRequested(String entrada) {
        if (!motor.creatorSide() || !motor.conversationForeground || !isCommand(entrada)) return "Solo una petición explícita del propietario verificado, con el chat abierto, puede iniciar una propuesta de código.";
        final salve.core.identity.IdentityManager identity = salve.core.identity.IdentityManager.get(motor.context);
        final long ownerGeneration = identity.session().generation();

        if (motor.llm == null || motor.llm.isLoading())
            return "Necesito mi modelo cargado para escribir el cambio. Espera a que diga «activo» y pídemelo otra vez.";
        JsonObject exam = lastExam();
        // Desde el chat solo con la orden explícita de Bryan («abre un PR»).
        JsonObject sleepCandidate = SleepImprovementRuntime.eligibleCandidate(motor.context, exam);
        JsonObject candidate = sleepCandidate != null ? sleepCandidate
                : salve.core.synergy.SynergyEvolution.candidate(exam);
        // Cambio dirigido: Bryan dice qué quiere y ella busca en su propio código dónde va.
        String goal = salve.core.selfpr.SelfChangeScope.goal(entrada);
        if (goal != null) {
            String chosen = salve.core.selfpr.SelfChangeScope.choose(
                    salve.core.mind.SelfCodeLoader.get(motor.context), goal);
            if (chosen == null) return "He buscado en mi código y no encuentro un módulo que pueda tocar para «" + goal
                    + "». Puedo cambiar casi todo mi núcleo, pero no mi examen, la puerta de mis PR, la identidad ni los datos privados. "
                    + "Dime el nombre del archivo o descríbelo de otra forma.";
            candidate = new JsonObject();
            candidate.addProperty("issue_id", "");
            candidate.addProperty("source_module_candidate", chosen);
            candidate.addProperty("observed_failures", 0);
        }
        if (candidate == null) return exam == null
                ? "Primero necesito examinarme para saber qué arreglar: dime «hazte el examen» y luego «abre un PR»."
                : "En mi último examen no hay un fallo repetido (al menos dos casos) en un módulo que sepa tocar. "
                + "No voy a cambiar código sin una razón medida.";
        String issueId = candidate.get("issue_id").getAsString();
        String path = candidate.get("source_module_candidate").getAsString();
        // Fuera del examen (registro, revisión de su código, investigación, sueño) el candidato trae su propio
        // problema, idea y pruebas (EvolutionSignals); del examen salen del catálogo de siempre.
        String origin = text(candidate, "fuente"), verify = text(candidate, "verificar");
        boolean observedElsewhere = goal == null && !origin.isEmpty() && !"Examen".equals(origin);
        String[] what = goal != null || observedElsewhere ? null : salve.core.evaluation.ImprovementProposals.problem(issueId);
        String problem = goal != null ? goal : observedElsewhere ? text(candidate, "problem") : what == null ? issueId : what[0];
        String idea = goal != null ? "el cambio que lo consiga, sin quitar nada de lo que ya funciona"
                : observedElsewhere ? text(candidate, "idea") : what == null ? "arreglarlo de verdad" : what[1];
        List<String> examples = new java.util.ArrayList<>();
        if (observedElsewhere && candidate.has("examples") && candidate.get("examples").isJsonArray())
            for (com.google.gson.JsonElement e : candidate.getAsJsonArray("examples")) examples.add(e.getAsString());
        else if (goal == null) examples = salve.core.evaluation.ImprovementProposals.examples(exam, issueId, 3);
        if (!salve.core.selfpr.SelfChangeScope.allowed(path))
            return "Ese archivo no lo puedo tocar yo: es parte de lo que me mide o me autoriza.";

        GitHubSelfPr github = new GitHubSelfPr(null);
        String revision, source;
        try {
            motor.estado("Leyendo mi código en GitHub: " + path + "…");
            revision = github.headRevision();
            source = github.source(revision, path);
        } catch (java.io.IOException failed) {
            return "No pude leer mi código en GitHub: " + failed.getMessage() + ".";
        }

        int budget = Math.max(1200, Math.min(2600, motor.llm.getConversationPromptBudgetChars() - 1200));
        String excerpt = SelfPatch.excerpt(source, SelfPatch.keywords(issueId,
                goal != null ? java.util.Collections.singletonList(goal) : examples), budget);
        String error = null, model = "";
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            if (motor.closed) return "Lo dejé a medias porque se cerró la sesión.";
            motor.estado("Escribiendo mi parche para «" + problem + "» (intento " + attempt + " de " + ATTEMPTS + ")…");
            ModelResult result = motor.llm.generateLocalResult(
                    SelfPatch.prompt(problem, idea, examples, path, excerpt, error, goal != null, origin),
                    SalveLLM.Role.PLANIFICADOR, null);
            if (result == null || !result.isSuccess()) {
                error = "mi modelo no respondió" + (result == null || result.getError() == null ? "" : ": " + result.getError());
                continue;
            }
            model = result.getProvider() == null ? "" : result.getProvider();
            try {
                SelfPatch.Reply reply = SelfPatch.parse(result.getText());
                String changed = SelfPatch.apply(source, reply.edits);
                String syntax = SelfPatch.syntaxProblem(source, changed);
                if (syntax != null) throw new SelfPatch.PatchError(syntax);
                List<String> risks = SelfPatch.risks(source, changed);
                if (!risks.isEmpty()) throw new SelfPatch.PatchError("añade llamadas no permitidas: " + String.join(", ", risks));
                String patch = SelfPatch.unifiedDiff(path, source, changed);
                if (motor.closed || !motor.conversationForeground || !motor.creatorSide()
                        || ownerGeneration != identity.session().generation())
                    return "La sesión de autorización cambió. No guardé el borrador.";
                File draft = SelfPatch.saveLocalDraft(motor.context.getFilesDir(), path, revision, source, patch,
                        () -> motor.closed || !motor.conversationForeground || !motor.creatorSide()
                                || ownerGeneration != identity.session().generation());
                if (draft == null) return "La sesión cambió. No guardé ningún borrador.";
                salve.core.trace.ExecutionTrace.note("BORRADOR LOCAL", path + "\nRevisión: " + revision);
                return "He preparado un borrador local, sin enviarlo ni ejecutarlo. Revisión: " + revision
                        + ". Archivo: " + draft.getName() + ". Requiere revisión humana antes de cualquier envío o modificación.";
            } catch (SelfPatch.PatchError rejected) {
                error = rejected.getMessage();
                Log.i(TAG, "Intento " + attempt + " descartado.");
            } catch (java.io.IOException failed) {
                return "No pude conservar el borrador local.";
            }
        }
        salve.core.trace.ExecutionTrace.note("PROPUESTA DE CÓDIGO DESCARTADA", path + "\n" + error);
        return "Lo intenté " + ATTEMPTS + " veces con «" + problem + "» y no me salió un parche válido (" + error
                + "). No he enviado nada a GitHub. Puedes verlo en el Registro de ejecución.";
    }

    String status() {
        if (!motor.creatorSide() || !motor.conversationForeground) return "Necesito una sesión verificada.";
        StringBuilder out = new StringBuilder("Mis propuestas se conservan como borradores locales, no enviados.");
        String drafts = SelfPatch.localDraftSummary(motor.context.getFilesDir());
        if (!drafts.isEmpty()) out.append("\n").append(drafts);
        String verification = salve.core.selfpr.SelfVerification.state(motor.context);
        if (!verification.isEmpty()) out.append("\n").append(verification);
        return out.toString();
    }

    private static String text(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private File lineageFile() { return new File(new File(motor.context.getFilesDir(), "selfpr"), "linaje.jsonl"); }

    private String modelName() {
        try { return motor.getModelStatusDescription(); } catch (RuntimeException unknown) { return ""; }
    }

    private JsonObject lastExam() {
        return salve.core.evaluation.ExamReceiptStore.read(motor.context.getFilesDir());
    }
}
