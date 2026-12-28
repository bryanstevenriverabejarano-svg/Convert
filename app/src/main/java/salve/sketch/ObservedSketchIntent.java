package salve.sketch;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only an explicit drawing reference, never a generic mention of an image. */
public final class ObservedSketchIntent {
    private static final Pattern DRAW = Pattern.compile("\\b(?:dibuja|dibujame|dibujar|boceta|ilustra|haz (?:un|tu) boceto|calca)\\b");
    private static final Pattern REFERENCE = Pattern.compile("\\b(?:lo que (?:acabas de|acabaste de) (?:ver|observar|mirar)|(?:imagen|foto|fotografia) (?:que )?(?:acabas de|acabaste de) (?:ver|mirar|observar|abrir)|(?:imagen|foto|fotografia) que (?:viste|observaste|abriste)|(?:ultima|anterior) (?:imagen|foto|fotografia)|imagen original)\\b");
    private static final Pattern NO_SEARCH = Pattern.compile("\\b(?:no (?:busques|buscas|busque|buscar|consultes|abras|uses|utilices)|sin (?:buscar|consultar|usar|utilizar))\\b.{0,45}\\b(?:otra|otras|imagen|imagenes|foto|fotos|referencia|referencias|internet|web|google)\\b|\\bsin internet\\b");
    private ObservedSketchIntent() {}
    public static boolean requested(String value) {
        String text = normalize(value);
        return !text.startsWith("no ") && DRAW.matcher(text).find() && REFERENCE.matcher(text).find();
    }
    public static boolean explicitWebReference(String value) {
        String text = normalize(value);
        return requested(value) && text.matches(".*\\b(?:web|internet|pagina|abriste|abrir|descargaste|descargar)\\b.*");
    }
    public static boolean forbidsSearch(String value) {
        return CompositionGeometryEvidence.explicitPrimitiveExercise(value) || NO_SEARCH.matcher(normalize(value)).find() || ((DrawingRequestText.ownImagination(value) || DrawingRequestText.forbidsRepertoire(value))
                && !DrawingRequestText.requestsReferences(value));
    }
    private static String normalize(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]+", " ").trim().replaceAll("\\s+", " ");
    }
}
