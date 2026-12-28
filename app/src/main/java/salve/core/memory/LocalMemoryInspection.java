package salve.core.memory;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/**
 * An explicitly scoped inspection of this phone's durable memory, not a public
 * research request nor a memory-writing instruction. The caller supplies only
 * a verified, read-only local lookup; stored prose never becomes a command.
 */
public final class LocalMemoryInspection {
    private static final int MAX_TOPIC = 400;
    private static final Pattern REQUEST = Pattern.compile(
            "^[¿¡\\s]*(?:(?:salve|oye|por favor|ahora)[,;:]?\\s+)*"
            + "(?:no (?:guardes|anotes|registres|almacenes) nada(?: nuevo)?[.!;,:]\\s*)?"
            + "(?:(?:puedes|podrias|quiero que|necesito que|te pido que)\\s+)?"
            + "(busca(?:r|s|me|lo)?|busques|consulta(?:r|s)?|consultes|revisa(?:r|s)?|"
            + "revises|mira(?:r)?|encuentra|recupera(?:r|s)?|recuperes|muestrame|ensename)"
            + "(?:\\s+(?:solo|solamente|unicamente|exclusivamente))?\\s+"
            + "(?:(en|dentro de|entre)\\s+)?(?:tus|mis|nuestros|tu|mi|nuestra)\\s+"
            + "(?:recuerdos?|memoria)(?:\\s+(?:durader[oa]s?|local(?:es)?|persistentes?|"
            + "guardad[oa]s?|a largo plazo|de largo plazo))*\\b(.*)$");
    // An ordinary "¿recuerdas...?" is conversation; only an explicit local
    // source restriction at the end opts it into this protected route.
    private static final Pattern RECALL_SCOPE = Pattern.compile(
            "^[¿¡\\s]*(?:(?:salve|oye|por favor)[,;:]?\\s+)*"
            + "(?:no (?:guardes|anotes|registres|almacenes) nada(?: nuevo)?[.!;,:]\\s*)?"
            + "(?:recuerdas|te acuerdas(?: de)?|recuerdame|que recuerdas(?: de|sobre)?"
            + "|dime que recuerdas(?: de|sobre)?)\\b\\s+(.*?)"
            + "[?!.;,:]?\\s+(?:(?:responde|contesta|dime|usa|utiliza|consulta)\\s+)?"
            + "(?:solo|solamente|unicamente|exclusivamente)\\s+"
            + "(?:(?:de|desde|con|en|usando|consultando)\\s+)?"
            + "(?:(?:tu|tus|la|los)\\s+)?(?:memoria local|memoria duradera|memoria persistente"
            + "|recuerdos locales|recuerdos duraderos|recuerdos guardados)\\b"
            + "[.!?\\s]*(?:no guardes nada(?: nuevo)?[.!?\\s]*)?$");
    private static final Pattern REMOTE_RESTORE = Pattern.compile(
            "^(?:recupera(?:r|s)?|recuperes)$");
    private static final Pattern REMOTE_TARGET = Pattern.compile(
            "^(?:de|desde|en) (?:pcloud|la nube)(?:[.!?]?|\\s+por favor[.!?]?)$");
    private static final Pattern TRAILING = Pattern.compile(
            "(?:[.!?;]|(?:^|\\s+)(?:(?:y )?(?:no guardes|sin guardar|no anotes|no registres|"
            + "no almacenes|no busques en internet|sin internet|sin usar internet|sin consultar internet|"
            + "dime (?:que fuente|que recuerdas)|por favor)\\b))");
    private static final Pattern SOURCE = Pattern.compile("recuerdos:[0-9]+");
    private static final String LIMIT = "Solo consulté registros de este móvil. No he verificado el original de la conversación "
            + "ni su existencia en pCloud; no he enviado esta consulta a Internet ni guardado un recuerdo nuevo.";
    private static final String DENIED = "Para consultar recuerdos privados necesito una sesión del propietario verificada "
            + "al enviar esta solicitud y durante la lectura. No he consultado ni transmitido recuerdos.";

    private LocalMemoryInspection() { }

    public static final class Request {
        public final String topic;
        private Request(String topic) { this.topic = topic; }
    }

    public static Request parse(String input) {
        String text = FastText.foldWords(input);
        Matcher request = REQUEST.matcher(text);
        if (!request.matches()) {
            Matcher recall = RECALL_SCOPE.matcher(text);
            if (!recall.matches()) return null;
            return new Request(recall.group(1).replaceFirst("[?!.;,:]+$", "").trim());
        }
        String verb = request.group(1), preposition = request.group(2);
        String tail = request.group(3).replaceFirst("^[\\s,:]+", "").trim();
        // Preserve the existing bare pCloud recovery request. A scoped lookup
        // ("busca EN tus recuerdos...") never starts a cloud restore.
        boolean bare = text.matches(".*\\b(?:recuerdos?|memoria)[.!?]*$");
        if (REMOTE_RESTORE.matcher(verb).matches() && preposition == null
                && ((bare && tail.matches("[.!?]*")) || REMOTE_TARGET.matcher(tail).matches())) return null;
        Matcher end = TRAILING.matcher(tail);
        if (end.find()) tail = tail.substring(0, end.start());
        tail = tail.trim().replaceFirst("^sobre\\s+", "");
        return new Request(tail);
    }

    public static boolean handles(String input) { return parse(input) != null; }

    public enum Status { CANDIDATES, EMPTY, ERROR, DENIED, CLARIFY }
    public static final class Outcome {
        public final Status status;
        public final String answer;
        public final ConversationMemoryGrounding.Result evidence;
        public final int displayedSources;
        private Outcome(Status status, String answer, ConversationMemoryGrounding.Result evidence) {
            this(status, answer, evidence, 0);
        }
        private Outcome(Status status, String answer, ConversationMemoryGrounding.Result evidence, int displayedSources) {
            this.status = status; this.answer = answer; this.evidence = evidence;
            this.displayedSources = displayedSources;
        }
    }

    /**
     * Authority belongs to the actual dispatch session, not the contents of the
     * requested topic. A fictional title or quotation is not a fictional speaker.
     * An actual active interactive story remains ineligible.
     */
    public static boolean verifiedOwnerForRead(salve.core.identity.SessionIdentity dispatched,
            salve.core.identity.SessionIdentity current, long stamp, boolean activeStory, long now) {
        return ownerReadStatus(dispatched, current, stamp, activeStory, now) == OwnerReadStatus.ALLOWED;
    }

    /** Coarse denial reason for the execution trace; no identity labels, query or private data. */
    public enum OwnerReadStatus { ALLOWED, SESSION_CHANGED, NO_DISPATCH_PROOF, PROOF_EXPIRED_OR_REVOKED, ACTIVE_STORY }
    public static OwnerReadStatus ownerReadStatus(salve.core.identity.SessionIdentity dispatched,
            salve.core.identity.SessionIdentity current, long stamp, boolean activeStory, long now) {
        if (dispatched == null || dispatched != current) return OwnerReadStatus.SESSION_CHANGED;
        if (stamp <= 0) return OwnerReadStatus.NO_DISPATCH_PROOF;
        if (dispatched.memoryAuthor(stamp, false, now)
                != salve.core.identity.SessionIdentity.MemoryAuthor.VERIFIED_OWNER)
            return OwnerReadStatus.PROOF_EXPIRED_OR_REVOKED;
        return activeStory ? OwnerReadStatus.ACTIVE_STORY : OwnerReadStatus.ALLOWED;
    }

    /** Verification is checked both before and after the single local read. */
    public static Outcome read(Request request, BooleanSupplier verifiedOwner,
                               Function<String, ConversationMemoryGrounding.Result> localRead) {
        if (!authorized(verifiedOwner)) return new Outcome(Status.DENIED, DENIED, null);
        if (request == null || request.topic.isEmpty() || request.topic.length() > MAX_TOPIC)
            return new Outcome(Status.CLARIFY,
                    "Indica un tema concreto de hasta 400 caracteres para consultar mis recuerdos locales. No he guardado nada.", null);
        ConversationMemoryGrounding.Result result;
        try { result = localRead.apply(request.topic); }
        catch (RuntimeException unavailable) { result = ConversationMemoryGrounding.Result.unavailable(); }
        if (!authorized(verifiedOwner)) return new Outcome(Status.DENIED,
                "La verificación de propietario dejó de estar vigente; no muestro los resultados privados. No se realizó una nueva búsqueda web ni se guardó otro recuerdo.", null);
        if (result == null || result.getStatus() == ConversationMemoryGrounding.Status.ERROR)
            return new Outcome(Status.ERROR, "No pude leer la memoria local. Un fallo de lectura no demuestra que falte el recuerdo. " + LIMIT, result);
        List<String> records = describe(result.getDataContext());
        if (records.isEmpty()) {
            if (result.hasEvidence() || result.getStatus() == ConversationMemoryGrounding.Status.PARTIAL)
                return new Outcome(Status.ERROR, "No pude presentar una fuente local de memoria utilizable; la consulta no es concluyente. " + LIMIT, result);
            return new Outcome(Status.EMPTY, "No recuperé una coincidencia en la memoria duradera disponible en este móvil. "
                    + "Eso no demuestra que la conversación no exista ni que no esté en pCloud. " + LIMIT, result);
        }
        String introduction = result.getStatus() == ConversationMemoryGrounding.Status.PARTIAL
                ? "Lectura parcial: recuperé estos registros candidatos, sin confirmar el diálogo completo:"
                : "Recuperé estos registros candidatos de la memoria duradera. Pueden coincidir en parte; no prueban el diálogo completo:";
        return new Outcome(Status.CANDIDATES, introduction + "\n\n"
                + String.join("\n\n", records) + "\n\n" + LIMIT, result, records.size());
    }

    private static boolean authorized(BooleanSupplier owner) {
        try { return owner != null && owner.getAsBoolean(); }
        catch (RuntimeException failed) { return false; }
    }

    /** Render only structured Room evidence produced by ConversationMemoryGrounding. */
    static List<String> describe(String context) {
        List<String> records = new ArrayList<>();
        if (context == null) return records;
        for (String line : context.split("\\n")) {
            if (!line.startsWith("{") || records.size() >= 3) continue;
            try {
                JsonObject row = JsonParser.parseString(line).getAsJsonObject();
                String source = field(row, "fuente"), quote = field(row, "texto").trim();
                if (!SOURCE.matcher(source).matches() || quote.isEmpty()) continue;
                String storage = "pcloud_restaurado".equals(field(row, "origen"))
                        ? "copia local restaurada de pCloud" : "registro local";
                String nature = field(row, "naturaleza");
                String kind = ExplicitMemorySave.NOTE_TAG.equals(nature)
                        ? "nota guardada por petición explícita (no confirma autoría del contenido)"
                        : "sintesis_agente".equals(nature) ? "síntesis derivada"
                        : "investigacion_publica".equals(nature) ? "investigación pública archivada, no conversación"
                        : "configuracion_sistema".equals(nature) ? "configuración, no conversación"
                        : "declaracion_usuario".equals(nature) && booleanField(row, "autor_propietario_verificado")
                        ? "declaración atribuida al propietario" : "autor no confirmado";
                String citation = "fragmento_nota_explicita".equals(field(row, "cita")) ? "fragmento de nota explícita"
                        : "nota_explicita".equals(field(row, "cita")) ? "texto de nota explícita"
                        : "fragmento_registro".equals(field(row, "cita")) ? "fragmento del registro"
                        : "resumen_derivado".equals(field(row, "cita")) ? "resumen derivado" : "texto del registro";
                String date = field(row, "fecha_legible");
                if (date.isEmpty()) date = field(row, "fecha_registro");
                if (date.isEmpty()) date = "no disponible";
                records.add("Fuente " + source + " · " + storage + " · " + kind
                        + ". Fecha de registro (no del hecho): " + date + ". " + citation + ": «" + quote + "»");
            } catch (RuntimeException malformed) { /* No invented citation from malformed data. */ }
        }
        return records;
    }

    private static String field(JsonObject row, String name) {
        JsonElement element = row.get(name);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
                ? element.getAsString() : "";
    }

    private static boolean booleanField(JsonObject row, String name) {
        JsonElement element = row.get(name);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()
                && element.getAsBoolean();
    }
}
