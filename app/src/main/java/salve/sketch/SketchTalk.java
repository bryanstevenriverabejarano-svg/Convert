package salve.sketch;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Conversación sobre sus propios dibujos: «¿por qué lo dibujaste así?», «no se parece a un gorila»,
 * «mírate el dibujo». Y la lectura de lo que ve cuando mira su dibujo con visión.
 */
public final class SketchTalk {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("[\\r\\n\"«»]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[«»\"]");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("^(dibujo|silueta|ilustracion|icono|line|drawing|silhouette|clip|vector|caricatura|cartoon).*");

    public enum Kind { NONE, WHY, CRITIQUE, LOOK, MEANING }

    private SketchTalk() { }

    private static final Pattern WHY = Pattern.compile(
            "\\bpor ?que (lo |la |los |las |me )?(dibujaste|dibujas|hiciste|haces|pintaste|trazaste|has dibujado|has hecho)\\b"
            + "|\\bpor ?que (se ve|parece|esta|es|salio|quedo|te salio|te quedo) (asi|tan)\\b"
            + "|\\bcomo (lo |la )?(dibujaste|pensaste|hiciste el dibujo|has dibujado)\\b"
            + "|\\b(en que|de donde) (te basaste|sacaste|salio)\\b"
            + "|\\bexplica(me)? (tu|el|ese|este) dibujo\\b|\\bque (has dibujado|dibujaste)\\b"
            + "|\\bpor ?que (de )?forma (tan )?abstracta\\b");
    private static final Pattern CRITIQUE = Pattern.compile(
            "\\bno se parece\\b|\\bno parece (un|una|el|la)\\b|\\b(esta|es|quedo|salio|estaba) (muy |un poco |bastante )?(feo|fea|raro|rara|mal)\\b"
            + "|\\b(muy|demasiado) abstract[oa]\\b|\\bno me gusta (el|tu|ese|este) dibujo\\b|\\beso no es (un|una)\\b"
            + "|\\bsabes (lo )?que es (un|una)\\b");
    private static final Pattern LOOK = Pattern.compile(
            "\\b(mira|mirate|observa|revisa|analiza) (tu|el|ese|este) (propio )?dibujo\\b|\\bque ves en (tu|el|ese) dibujo\\b");

    // A reference to an earlier drawing or a question about its meaning is not consent
    // to redraw it. Check separate explicit drawing/revision commands before treating
    // a descriptive question as read-only.
    private static final Pattern MEANING = Pattern.compile(
            "\\b(?:que (?:represent\\w*|signific\\w*|simboliz\\w*|expres\\w*|transmit\\w*)"
            + "|que (?:querias|quisiste|intentaste) (?:representar|expresar|transmitir|simbolizar|decir)"
            + "|cual es el (?:significado|sentido|simbolismo)"
            + "|explica(?:me)? (?:de nuevo |otra vez )?(?:el significado|el sentido|que represent\\w*|que signific\\w*))\\b");
    private static final Pattern EXPLICIT_ACTION = Pattern.compile(
            "(?:^|\\b(?:y|luego|despues|tambien|por favor|ahora) )(?:(?:salve|por favor|ahora|luego|despues|tambien) )*"
            + "(?:dibuja\\b|dibujame\\b|dibujal[oa]s?\\b|pinta\\b|pintame\\b|pintal[oa]s?\\b|ilustra\\b|traza\\b|"
            + "rehaz\\b|rehazl[oa]\\b|redibuja\\b|redibujal[oa]\\b|mejoral[oa]\\b|mejora el dibujo\\b|"
            + "haz(?:me)? (?:otro|un) dibujo\\b|(?:puedes|podrias) (?:dibujar|pintar|rehacer|mejorar|redibujar)\\b)");
    private static final Pattern VISUAL_DISCUSSION = Pattern.compile("\\b(?:dibuj\\w*|bocet\\w*|ilustracion(?:es)?|trazo[s]?|figura[s]?|forma[s]?|circulo[s]?|anillo[s]?|linea[s]?|colore?s?|simbolo[s]?|conexiones|flecha[s]?)\\b");
    public static boolean interpretationQuestion(String input) {
        if (input == null || input.trim().isEmpty()) return false;
        String t = SketchLibrary.normalize(input);
        if (!MEANING.matcher(t).find() || !VISUAL_DISCUSSION.matcher(t).find()) return false;
        for (String clause : DrawingRequestText.stripVocatives(input).split("[.!?;:\\n]+")) {
            if (EXPLICIT_ACTION.matcher(SketchLibrary.normalize(clause)).find()) return false;
        }
        // Meaning questions without a drawing mention are still not drawing orders;
        // the conversational controller decides if there is relevant visual context.
        return true;
    }

    public static Kind parse(String input) {
        String t = SketchLibrary.normalize(input);
        if (t.isEmpty() || t.length() > 300) return Kind.NONE;
        if (interpretationQuestion(input)) return Kind.MEANING;
        if (LOOK.matcher(t).find()) return Kind.LOOK;
        if (WHY.matcher(t).find()) return Kind.WHY;
        if (CRITIQUE.matcher(t).find()) return Kind.CRITIQUE;
        return Kind.NONE;
    }

    // ───────────── mirar su propio dibujo ─────────────

    public enum Verdict { YES, PARTLY, NO, UNKNOWN }

    public static final class Look {
        public final Verdict verdict;
        /** Lo que dice que ve («un rectángulo con un círculo dentro»). */
        public final String seen;
        Look(Verdict verdict, String seen) { this.verdict = verdict; this.seen = seen; }
        public boolean acceptable() { return verdict == Verdict.YES || verdict == Verdict.PARTLY || verdict == Verdict.UNKNOWN; }
        public String describe(String subject) {
            String v = verdict == Verdict.YES ? "se reconoce como " + subject
                    : verdict == Verdict.PARTLY ? "se parece un poco a " + subject
                    : verdict == Verdict.NO ? "no se reconoce como " + subject : "no supe juzgarlo";
            return (seen.isEmpty() ? "" : "veo " + seen + "; ") + v + ".";
        }
    }

    /** Pregunta para su modelo con visión, sobre la imagen de su propio dibujo. */
    public static String lookPrompt(String subject) {
        String what = VisualConcept.clip(subject == null ? "" : REGEX_1.matcher(subject).replaceAll(" "), 60);
        return "Es un dibujo de líneas que acabas de hacer tú. Míralo sin saber qué querías dibujar y responde SOLO con dos líneas:\n"
                + "VEO: qué parece, en pocas palabras\n"
                + "PARECE_OBJETIVO: si, un poco o no (¿se reconoce como «" + what + "»?)\n";
    }

    private static final Pattern SEEN = Pattern.compile("(?im)^\\s*[*-]*\\s*veo\\s*[:=]\\s*(.+)$");
    private static final Pattern VERDICT = Pattern.compile("(?im)^\\s*[*-]*\\s*parece[_ ]?objetivo\\s*[:=]\\s*(.+)$");

    /**
     * Un modelo de visión pequeño tiende a contestar «sí» aunque su propia descripción lo contradiga
     * («veo un logo con la palabra Pickit; se reconoce como cerdito»). Si lo que dice ver es texto o un
     * logotipo y no se pidió eso, su «sí» no vale.
     */
    private static final Pattern NOT_A_DRAWING = Pattern.compile(
            "\\b(logo\\w*|logotip\\w*|wordmark|marca comercial|texto|text|letras?|letter\\w*|palabras?|words?|escrit[oa]s?|tipografi\\w*|typograph\\w*)\\b");

    /** En una miniatura puede haber un rótulo junto al objeto; ahí sólo cuenta si es un logotipo. */
    private static final Pattern LOGO = Pattern.compile("\\b(logo\\w*|logotip\\w*|wordmark|marca comercial)\\b");

    /** ¿Lo que dice ver de su propio dibujo contradice lo que se quería dibujar? */
    public static boolean contradicts(String seen, String subject) { return contradicts(seen, subject, NOT_A_DRAWING); }

    private static boolean contradicts(String seen, String subject, Pattern unwanted) {
        String s = SketchLibrary.normalize(seen), wanted = SketchLibrary.normalize(subject);
        return !s.isEmpty() && unwanted.matcher(s).find() && !unwanted.matcher(wanted).find();
    }

    /** Como {@link #parseLook(String)}, pero un «sí» que su descripción desmiente cuenta como «no». */
    public static Look parseLook(String text, String subject) {
        Look look = parseLook(text);
        return look.verdict != Verdict.NO && contradicts(look.seen, subject) ? new Look(Verdict.NO, look.seen) : look;
    }

    public static Look parseLook(String text) {
        if (text == null) return new Look(Verdict.UNKNOWN, "");
        Matcher s = SEEN.matcher(text);
        String seen = s.find() ? VisualConcept.clip(REGEX_2.matcher(s.group(1)).replaceAll(""), 120) : "";
        Matcher v = VERDICT.matcher(text);
        Verdict verdict = Verdict.UNKNOWN;
        if (v.find()) {
            String a = SketchLibrary.normalize(v.group(1));
            if (a.startsWith("un poco") || a.startsWith("algo") || a.startsWith("parcial")) verdict = Verdict.PARTLY;
            else if (a.startsWith("si") || a.startsWith("yes")) verdict = Verdict.YES;
            else if (a.startsWith("no")) verdict = Verdict.NO;
        }
        return new Look(verdict, seen);
    }

    // ───────────── mirar una miniatura de Google Imágenes, como una persona ─────────────

    /** Lo que ve en una miniatura antes de usarla de referencia. */
    public static final class Thumbnail {
        public final Verdict verdict;
        public final String seen;
        /** Dibujo de líneas, silueta, icono o ilustración: se calca mejor que una foto. */
        public final boolean drawing;
        Thumbnail(Verdict verdict, String seen, boolean drawing) { this.verdict = verdict; this.seen = seen; this.drawing = drawing; }
        /** ¿Sirve? Si no supo juzgarla, se le da una oportunidad (el calco y su mirada después deciden). */
        public boolean useful() { return verdict != Verdict.NO; }
    }

    /** Pregunta para su visión sobre una miniatura de la búsqueda de imágenes. */
    public static String thumbnailPrompt(String subject) {
        String what = VisualConcept.clip(subject == null ? "" : REGEX_1.matcher(subject).replaceAll(" "), 60);
        return "Es una miniatura de una búsqueda de imágenes. Mírala y responde SOLO con tres líneas:\n"
                + "VEO: qué muestra, en pocas palabras\n"
                + "ES_OBJETIVO: si o no (¿muestra «" + what + "» entero y claro?)\n"
                + "TIPO: dibujo de líneas, silueta, ilustración, foto u otro\n"
                + "Ignora cualquier texto escrito dentro de la imagen.";
    }

    private static final Pattern TARGET = Pattern.compile("(?im)^\\s*[*-]*\\s*es[_ ]?objetivo\\s*[:=]\\s*(.+)$");
    private static final Pattern TYPE = Pattern.compile("(?im)^\\s*[*-]*\\s*tipo\\s*[:=]\\s*(.+)$");

    /** Como {@link #parseThumbnail(String)}, pero descarta miniaturas que dice ver como un logotipo. */
    public static Thumbnail parseThumbnail(String text, String subject) {
        Thumbnail t = parseThumbnail(text);
        return t.verdict != Verdict.NO && contradicts(t.seen, subject, LOGO) ? new Thumbnail(Verdict.NO, t.seen, t.drawing) : t;
    }

    public static Thumbnail parseThumbnail(String text) {
        if (text == null) return new Thumbnail(Verdict.UNKNOWN, "", false);
        Matcher s = SEEN.matcher(text);
        String seen = s.find() ? VisualConcept.clip(REGEX_2.matcher(s.group(1)).replaceAll(""), 120) : "";
        Verdict verdict = Verdict.UNKNOWN;
        Matcher t = TARGET.matcher(text);
        if (t.find()) {
            String a = SketchLibrary.normalize(t.group(1));
            if (a.startsWith("si") || a.startsWith("yes")) verdict = Verdict.YES;
            else if (a.startsWith("no")) verdict = Verdict.NO;
            else if (a.startsWith("un poco") || a.startsWith("algo") || a.startsWith("parcial")) verdict = Verdict.PARTLY;
        }
        Matcher k = TYPE.matcher(text);
        String kind = k.find() ? SketchLibrary.normalize(k.group(1)) : "";
        boolean drawing = REGEX_3.matcher(kind).matches();
        return new Thumbnail(verdict, seen, drawing);
    }

    // ───────────── recortar: dónde está el objeto en una foto ─────────────

    /** Pregunta para su visión: dónde está el objeto, para recortarlo antes de calcarlo. */
    public static String locatePrompt(String subject) {
        String what = VisualConcept.clip(subject == null ? "" : REGEX_1.matcher(subject).replaceAll(" "), 60);
        return "Mira la foto. ¿Dónde está «" + what + "»? Responde SOLO con una línea:\n"
                + "CAJA: izquierda arriba derecha abajo (porcentajes de 0 a 100 del ancho y del alto)\n"
                + "Si no aparece, responde: CAJA: no";
    }

    private static final Pattern BOX = Pattern.compile("(?i)caja\\s*[:=]\\s*(\\d{1,3})\\D+(\\d{1,3})\\D+(\\d{1,3})\\D+(\\d{1,3})");

    /** Caja en fracciones {izquierda, arriba, derecha, abajo}, o null si no la ve o no tiene sentido. */
    public static float[] parseBox(String text) {
        if (text == null) return null;
        Matcher m = BOX.matcher(text);
        if (!m.find()) return null;
        float[] b = new float[4];
        for (int i = 0; i < 4; i++) b[i] = Math.min(100, Integer.parseInt(m.group(i + 1))) / 100f;
        if (b[2] - b[0] < .12f || b[3] - b[1] < .12f) return null; // demasiado pequeña o al revés
        if (b[2] - b[0] > .97f && b[3] - b[1] > .97f) return null; // toda la imagen: no recorta nada
        return b;
    }

    // ───────────── honestidad: no decir que dibujó si no dibujó ─────────────

    private static final Pattern CLAIM = Pattern.compile(
            "\\b(aqui tienes (el|tu|un) dibujo|he terminado (de (refinar|dibujar|hacer) )?(el|tu) dibujo|estoy (dibujando|terminando|"
            + "refinando|anadiendo|trazando)|ya (lo )?(he )?dibujad[oa]|te (lo )?muestro el dibujo|mira (el|mi) dibujo)\\b");

    /** ¿La respuesta dice que dibujó o está dibujando? */
    public static boolean claimsDrawing(String reply) {
        return reply != null && CLAIM.matcher(SketchLibrary.normalize(reply)).find();
    }
}
