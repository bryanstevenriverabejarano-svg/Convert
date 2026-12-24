package salve.core.devicecontrol;

import salve.core.text.FastText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Decide qué elemento visible quiere tocar Bryan cuando lo nombra con sus palabras
 * («toca donde pone Clásicos», «dale a Buscar», «escribe en el buscador»).
 *
 * <p>Es lógica pura (sin Android) para poder probarla en la JVM. El servicio de accesibilidad
 * le pasa los candidatos visibles; aquí solo se puntúan. Nunca adivina: si dos elementos
 * empatan, devuelve ambigüedad para que Salve pregunte en vez de tocar el equivocado.
 */
public final class ScreenTargetMatcher {
    /** Por debajo de esta puntuación no se considera que el elemento sea el pedido. */
    static final int MIN_SCORE = 55;
    /** Diferencia mínima con el segundo mejor para no considerarlo empate. */
    static final int MIN_MARGIN = 8;

    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");
    // Palabras de la orden que no describen el elemento: «el botón de», «donde pone», «la opción»…
    private static final Pattern FILLER = Pattern.compile(
            "^(?:(?:el|la|los|las|un|una|al|a|en|de|del|donde|pone|dice|que|boton|opcion|icono|"
                    + "enlace|pestana|campo|apartado|seccion|texto|lo|sobre|encima)\\s+)+");

    private ScreenTargetMatcher() { }

    /** Un elemento visible de la pantalla, ya leído por el servicio. */
    public static final class Candidate {
        public final String label;
        public final boolean editable;
        public final boolean actionable;
        public final int left, top, right, bottom;

        public Candidate(String label, boolean editable, boolean actionable,
                         int left, int top, int right, int bottom) {
            this.label = label == null ? "" : label;
            this.editable = editable;
            this.actionable = actionable;
            this.left = left; this.top = top; this.right = right; this.bottom = bottom;
        }

        public int centerX() { return (left + right) / 2; }
        public int centerY() { return (top + bottom) / 2; }
        boolean hasArea() { return right > left && bottom > top; }
    }

    /** Resultado: índice elegido, o el motivo por el que no se elige ninguno. */
    public static final class Result {
        public enum Status { FOUND, NOT_FOUND, AMBIGUOUS }
        public final Status status;
        public final int index;
        public final List<String> alternatives;

        private Result(Status status, int index, List<String> alternatives) {
            this.status = status;
            this.index = index;
            this.alternatives = alternatives;
        }

        static Result found(int index) { return new Result(Status.FOUND, index, Collections.emptyList()); }
        static Result notFound() { return new Result(Status.NOT_FOUND, -1, Collections.emptyList()); }
        static Result ambiguous(List<String> labels) { return new Result(Status.AMBIGUOUS, -1, labels); }
        public boolean found() { return status == Status.FOUND; }
    }

    /** Limpia lo que dijo Bryan para quedarse con el nombre del elemento. */
    public static String normalizeWanted(String wanted) {
        String folded = FastText.collapseSpaces(NON_WORD.matcher(FastText.fold(wanted)).replaceAll(" ")).trim();
        String stripped = FILLER.matcher(folded + " ").replaceFirst("").trim();
        return stripped.isEmpty() ? folded : stripped;
    }

    static String normalizeLabel(String label) {
        return FastText.collapseSpaces(NON_WORD.matcher(FastText.fold(label)).replaceAll(" ")).trim();
    }

    /**
     * @param wantEditable si es true solo valen campos de texto (para escribir); un nombre vacío
     *                     elige el único campo visible, si solo hay uno.
     */
    public static Result match(String wanted, List<Candidate> candidates, boolean wantEditable) {
        if (candidates == null || candidates.isEmpty()) return Result.notFound();
        String target = wanted == null ? "" : normalizeWanted(wanted);
        if (target.isEmpty()) {
            if (!wantEditable) return Result.notFound();
            int only = -1;
            for (int i = 0; i < candidates.size(); i++) {
                Candidate c = candidates.get(i);
                if (!c.editable || !c.hasArea()) continue;
                if (only >= 0) return Result.ambiguous(labels(candidates, only, i));
                only = i;
            }
            return only >= 0 ? Result.found(only) : Result.notFound();
        }
        int best = -1, bestScore = 0, second = -1, secondScore = 0;
        for (int i = 0; i < candidates.size(); i++) {
            Candidate c = candidates.get(i);
            if (!c.hasArea() || (wantEditable && !c.editable) || (!wantEditable && !c.actionable)) continue;
            String label = normalizeLabel(c.label);
            int score = wantEditable && (target.equals("buscador") || target.equals("buscar"))
                    && label.equals("que te apetece escuchar") ? 100 : score(target, label);
            if (score > bestScore) {
                second = best; secondScore = bestScore;
                best = i; bestScore = score;
            } else if (score > secondScore) {
                second = i; secondScore = score;
            }
        }
        if (best < 0 || bestScore < MIN_SCORE) {
            return Result.notFound(); // named target is never replaced with an unrelated field
        }
        for (int i = 0; i < candidates.size(); i++) {
            if (i == best) continue;
            Candidate c = candidates.get(i);
            if (!c.hasArea() || (wantEditable && !c.editable) || (!wantEditable && !c.actionable)) continue;
            String label = normalizeLabel(c.label);
            int competitor = wantEditable && (target.equals("buscador") || target.equals("buscar"))
                    && label.equals("que te apetece escuchar") ? 100 : score(target, label);
            if (competitor >= MIN_SCORE && bestScore - competitor < MIN_MARGIN
                    && !sameElement(candidates.get(best), c))
                return Result.ambiguous(labels(candidates, best, i));
        }
        return Result.found(best);
    }

    private static boolean sameElement(Candidate a, Candidate b) {
        // Un botón y el texto que lleva dentro suelen tener los mismos límites: no es un empate.
        return a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom
                && normalizeLabel(a.label).equals(normalizeLabel(b.label)) && a.editable == b.editable;
    }

    private static List<String> labels(List<Candidate> candidates, int a, int b) {
        List<String> out = new ArrayList<>(2);
        out.add(candidates.get(a).label);
        out.add(candidates.get(b).label);
        return out;
    }

    /** 0..100. Exacto 100; empieza por / contiene palabras; tolera errores de dictado. */
    static int score(String wanted, String label) {
        if (wanted.isEmpty() || label.isEmpty()) return 0;
        if (wanted.equals(label)) return 100;
        String[] wantedWords = wanted.split(" ");
        String[] labelWords = label.split(" ");
        int score = 0;
        if (label.startsWith(wanted + " ") || label.startsWith(wanted)) score = 88;
        else if ((" " + label + " ").contains(" " + wanted + " ")) score = 82;
        else if (wanted.length() >= 4 && label.contains(wanted)) score = 74;
        // Lo que dijo contiene la etiqueta entera («dale al play del podcast» → «play»).
        else if (label.length() >= 3 && (" " + wanted + " ").contains(" " + label + " ")) score = 70;

        int matched = 0;
        for (String w : wantedWords) {
            if (w.length() < 2) continue;
            for (String l : labelWords) {
                if (l.equals(w) || (w.length() >= 4 && similar(w, l))) { matched++; break; }
            }
        }
        int meaningful = 0;
        for (String w : wantedWords) if (w.length() >= 2) meaningful++;
        if (meaningful > 0) {
            int coverage = 100 * matched / meaningful;
            // Penaliza etiquetas largas que solo comparten una palabra suelta.
            int extra = Math.max(0, labelWords.length - matched);
            score = Math.max(score, coverage - Math.min(30, extra * 6));
        }
        if (score < MIN_SCORE && wanted.length() >= 4 && similar(wanted, label)) score = 78;
        return Math.max(0, Math.min(99, score));
    }

    /** Distancia de edición pequeña respecto a la longitud (dictado: «clasicos» ~ «clasico»). */
    static boolean similar(String a, String b) {
        int max = Math.max(a.length(), b.length());
        if (max == 0 || Math.abs(a.length() - b.length()) > 2) return false;
        int allowed = max <= 5 ? 1 : 2;
        return distance(a, b, allowed) <= allowed;
    }

    private static int distance(String a, String b, int cap) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            int rowMin = cur[0];
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                rowMin = Math.min(rowMin, cur[j]);
            }
            if (rowMin > cap) return cap + 1;
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }

    /** Lo que Salve dice cuando no puede elegir: nunca toca a ciegas. */
    public static String explainMiss(String wanted, Result.Status status, List<String> alternatives,
                                     boolean editable) {
        String name = wanted == null || wanted.trim().isEmpty() ? null : wanted.trim();
        if (status == Result.Status.AMBIGUOUS && alternatives != null && alternatives.size() >= 2) {
            String a = alternatives.get(0).isEmpty() ? "un campo sin nombre" : "«" + alternatives.get(0) + "»";
            String b = alternatives.get(1).isEmpty() ? "otro campo sin nombre" : "«" + alternatives.get(1) + "»";
            return "Veo más de una opción que encaja: " + a + " y " + b + ". Dime cuál y la señalo.";
        }
        if (editable) return name == null
                ? "No veo ningún campo de texto en esta pantalla. Si es un buscador, pídeme antes que toque «Buscar»."
                : "No encuentro el campo «" + name + "» en esta pantalla. Si es un buscador, pídeme antes que toque «Buscar».";
        return name == null ? "Dime qué quieres que toque."
                : "No encuentro «" + name + "» en esta pantalla. Dímelo con el texto que ves o desplázate hasta que aparezca.";
    }
}
