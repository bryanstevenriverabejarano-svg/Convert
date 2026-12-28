package salve.sketch;

import java.util.regex.Pattern;

/** Keep explicit original compositions as complete briefs, rather than as four-word motif names. */
public final class OriginalSketchRequest {
    private static final Pattern DIRECT = Pattern.compile(
            "^(?:salve )?(?:por favor )?(?:dibuja|dibujame|pinta|pintame|ilustra|ilustrame|traza|trazame|"
            + "(?:crea|creame|haz|hazme|inventa|inventame) (?:un|una) (?:dibujo|ilustracion|composicion|escena))\\b");
    private static final Pattern COMPOSITION = Pattern.compile(
            "\\b(?:dibujo|ilustracion) (?:original|inventad[oa]|imaginari[oa])\\b"
            + "|^(?:salve )?(?:por favor )?(?:dibuja|dibujame|pinta|pintame|ilustra|ilustrame|traza|trazame|crea|creame|haz|hazme|inventa|inventame) "
            + "(?:un|una) (?:composicion|escena)\\b");
    private static final Pattern ORIGINAL_IDEA=Pattern.compile(
            "^(?:salve )?(?:por favor )?(?:dibuja|dibujame|pinta|pintame|ilustra|ilustrame|traza|trazame) (?:tu|una|la) (?:propia )?(?:idea|interpretacion|representacion|vision) original\\b");
    private static final Pattern RELATION = Pattern.compile("\\b(?:sobre|encima de|debajo de|a la derecha de|a la izquierda de|detras de|delante de)\\b");
    private static final Pattern REFERENCES = Pattern.compile("\\b(?:busca|buscar|consulta|consultar|usa|utiliza|con)\\b(?: \\w+){0,4} (?:referencias|imagenes|fotos|internet)\\b");
    private static final Pattern OBSERVED = Pattern.compile("\\b(?:de memoria|lo que (?:ves|viste|hay)|(?:de|segun|desde|como) (?:la|esta|esa|mi|tu|una) (?:foto|imagen)|(?:foto|imagen) (?:anterior|adjunta|seleccionada|que))\\b");
    private static final Pattern ADDITION = Pattern.compile("\\b(?:con|junto a|y)\\b");

    private OriginalSketchRequest() { }

    /** Empty means that the existing single motif, photo, and conversational paths still own the turn. */
    public static String brief(String input) {
        if (input == null) return "";
        if (input.trim().isEmpty() || input.length() > 400) return "";
        String raw = DrawingRequestText.command(input);
        if (CompositionGeometryEvidence.isClosedList(raw) && !DrawingRequestText.requestsReferences(raw)) return raw;
        String t = SketchLibrary.normalize(raw);
        if (!DIRECT.matcher(t).find() || OBSERVED.matcher(t).find()) return "";
        boolean imagination=DrawingRequestText.ownImagination(raw) || ORIGINAL_IDEA.matcher(t).find() || DrawingRequestText.forbidsRepertoire(raw);
        if (!ObservedSketchIntent.forbidsSearch(input) && (REFERENCES.matcher(t).find()
                || (imagination && DrawingRequestText.requestsReferences(input)))) return "";
        if (imagination) {
            // Imagination is an instruction about how to compose, not a subject name or permission
            // to re-search. Do not divert a personal portrait or an explicit revision of old work.
            if (DrawingRequestText.requestsReferences(input) || DrawingRequestText.revision(raw)
                    || SelfPortraitRequest.of(raw, "").any()) return "";
            return raw;
        }
        if (COMPOSITION.matcher(t).find()) return raw;
        // A spatially specified, compound local request should not be reduced to the first icon.
        if (ObservedSketchIntent.forbidsSearch(raw) && RELATION.matcher(t).find()
                && ADDITION.matcher(t).find()) return raw;
        return "";
    }

    /** The existing shape syntax stays intact, but its short name is not the user's full brief. */
    public static String prompt(String brief, String feedback) {
        String closed = CompositionGeometryEvidence.closedList(brief);
        if (!closed.isEmpty()) return "Construye un boceto geométrico nuevo, en un lienzo 0..100. x crece a la derecha, y hacia abajo. "
                + (FilledPrimitiveComposition.parse(brief)!=null
                    ? "Tú eliges todas las coordenadas y posiciones sin solapar figuras. El controlador aplica el color literal a cada contorno; no dupliques contornos ni escribas colores. "
                    : "Tú eliges todas las coordenadas. Las formas válidas pueden recolocarse después, sin cambiar sus contornos. ")
                + "Escribe exactamente una línea de comando y números por figura según el formato de cada línea; no escribas títulos, explicaciones ni adornos.\n"
                + "ORDEN DE FORMAS: " + CompositionGeometryEvidence.closedPrimitiveOrder(brief) + "\n"
                + CompositionGeometryEvidence.closedPrimitiveGuide(brief)
                + "ENCARGO: " + closed + "\n"
                + "Si no puedes proponer coordenadas válidas, responde none.\n"
                + (feedback == null ? "" : feedback);
        return ShapeProgram.prompt("composición nueva")
                + "\nENCARGO COMPLETO: «" + brief + "»\n"
                + "Conserva todos los objetos, cantidades y relaciones espaciales solicitados. "
                + "Planifica las posiciones en el mismo lienzo y escribe grupos # para las distintas partes visibles. "
                + "No reduzcas la escena a un solo símbolo, no copies los ejemplos. "
                + "Devuelve únicamente el programa de trazos.\n"
                + (feedback == null || feedback.isEmpty() ? "" : "REVISION DEL INTENTO ANTERIOR: " + feedback
                    + "\nReconstruye el dibujo completo, corrigiendo esos problemas.\n");
    }

    public static String reviewPrompt(String brief) {
        return "Mira los trazos de esta composición. Compara los objetos, cantidades y posiciones visibles "
                + "con el encargo completo: «" + brief + "». No supongas que algo está presente si no lo ves. "
                + "Responde solo en dos líneas: VEO: qué hay y qué falta o no coincide; "
                + "PARECE_OBJETIVO: si, un poco o no. Solo si se ven todos los requisitos puedes decir si.";
    }

    /** A concrete geometry error supplies feedback without first loading the visual model.
     * With no such evidence (including an unrecognized brief), visual review is unchanged. */
    public static boolean reviewBeforeCorrection(boolean usable, int failures) {
        return usable && failures == 0;
    }

    public static boolean needsCorrection(boolean usable, int failures, int grade) {
        return !usable || failures > 0 || (grade > 0 && grade < 3);
    }

    public enum GeometryChoice { FIRST, SECOND, REVIEW_BOTH }

    /** Exact same priority as the previous visual-first comparison: fewer independent defects
     * dominates the model's visual opinion. Ties still compare both reviews. */
    public static GeometryChoice compareGeometry(boolean firstUsable, int firstFailures, int secondFailures) {
        if (!firstUsable || secondFailures < firstFailures) return GeometryChoice.SECOND;
        if (secondFailures > firstFailures) return GeometryChoice.FIRST;
        return GeometryChoice.REVIEW_BOTH;
    }

    public static boolean preferOnTie(int firstGrade, int secondGrade) {
        return secondGrade > firstGrade;
    }

    /** A model's review is only an estimate: prefer higher grades, never treat it as external validation. */
    public static int reviewRank(SketchTalk.Look look) {
        if (look == null) return 0;
        switch (look.verdict) {
            case YES: return 3;
            case PARTLY: return 2;
            case NO: return 1;
            default: return 0;
        }
    }
}
