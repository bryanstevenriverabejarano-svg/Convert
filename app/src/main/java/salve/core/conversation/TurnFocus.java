package salve.core.conversation;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Requisitos del turno actual. Nunca transforma el historial en órdenes ni autoriza herramientas. */
public final class TurnFocus {
    private TurnFocus() {}
    private static final Pattern COUNT = Pattern.compile("\\b(dos|tres|cuatro|cinco|[2-5]) (?:ejemplos|motivos|componentes|razones|alternativas|propuestas|diferencias|mejoras|pasos|ideas)\\b");
    // Explicit request to enumerate a bounded number, independent of domain noun. Avoid
    // treating quantities, arithmetic, delays or historic mentions as list requirements.
    private static final Pattern EXPLICIT_COUNT = Pattern.compile(
            "^[¿¡ ]*(?:(?:por favor|please|salve)[, ]+)*(?:dame|dime|enumera|sugiere|propon|describe|menciona|lista|"
            + "(?:puedes|podrias) (?:darme|decirme|enumerar|sugerir)|me (?:das|darias|dices|dirias)|quisiera|me gustaria|i would like|i.d like|give me|tell me|list|name|suggest|describe|(?:can|would|could) you (?:give me|list|name|suggest|describe))\\s+"
            + "(?:exactamente\\s+|al menos\\s+|exactly\\s+|at least\\s+)?(dos|tres|cuatro|cinco|two|three|four|five|[2-5])\\s+(?:(?:de (?:los|las|estos|estas|esos|esas|aquellos|aquellas|mis|tus|sus|nuestros|nuestras|vuestros|vuestras)|of (?:the|these|those|my|your|their|our))\\s+)?([\\p{L}]+)\\b");
    private static final Pattern COUNT_PARTITIVE_PRONOUN = Pattern.compile(
            "^[¿¡ ]*(?:(?:por favor|please|salve)[, ]+)*(?:dame|dime|enumera|menciona|lista|quisiera|me gustaria|give me|tell me|list|name|suggest|i would like|i.d like)\\s+"
            + "(dos|tres|cuatro|cinco|two|three|four|five|[2-5])\\s+(?:de (?:ellos|ellas)|of them)\\b");
    private static final Pattern COUNT_RANGE = Pattern.compile("\\b(?:dos|tres|cuatro|cinco|two|three|four|five|[2-5])\\s+(?:o|or|a|to)\\s+(?:dos|tres|cuatro|cinco|two|three|four|five|[2-5])\\b");
    private static final Pattern NON_ITEMS = Pattern.compile("^(?:a|al|de|del|en|con|para|sin|hacia|hasta|por|mas|menos|entre|sobre|y|o|es|son|at|of|to|in|with|for|plus|minus|times|divided|and|or|"
            + "segundos?|minutos?|horas?|dias?|semanas?|meses?|anos?|seconds?|minutes?|hours?|days?|weeks?|months?|years?|"
            + "kilos?|kilogramos?|gramos?|litros?|mililitros?|metros?|centimetros?|euros?|dolares?|libras?|tazas?|onzas?|kilometros?|tercios?|cuartos?|medios?|kg|cm|ml|gb|mb|"
            + "kilograms?|grams?|liters?|litres?|meters?|metres?|dollars?|pounds?|cups?|ounces?|kilometers?|kilometres?|thirds?|quarters?|halves?|mil|millones?|hundred|thousand|million|paginas?|pages?)$");
    private static final Pattern END = Pattern.compile("(?:^|\\s)([1-9])[.)](?:\\s*\\.*…?)$");
    private static final Pattern NEXT = Pattern.compile("^[¿ ]*([1-9])\\s*\\?+$");
    private static final Pattern SELF = Pattern.compile("\\b(tu propia|tu funcionamiento|sobre ti misma|tus propias|puedes hacer|has cambiado|has aprendido|tu desarrollo|tu ultimo error|tu arquitectura|dedujiste tu)\\b");
    // Explicit, self-contained passage tasks; not a general question classifier.
    private static final Pattern READING_FRAME = Pattern.compile(
            "^(?:ejercicio (?:ficticio |inventado |hipotetico |imaginario )?"
            + "(?:de )?(?:comprension(?: lectora| de (?:texto|lectura))?|lectura)"
            + "|comprension(?: lectora| de (?:texto|lectura))?|lee (?:este|el siguiente) texto)\\s*:");
    private static final Pattern FICTIONAL_READING = Pattern.compile("^ejercicio (?:ficticio|inventado|hipotetico|imaginario)\\b");
    private static final Pattern PRIOR_QUESTION = Pattern.compile(
            "\\b(?:ejercicio anterior|texto anterior|pregunta anterior|respuesta anterior|mismo ejercicio|recuerdas|recordabas|dijiste|otra vez)\\b");
    private static final Pattern SELF_QUESTION = Pattern.compile(
            "\\b(?:quien eres|como te llamas|cual es tu nombre|quien soy)\\b");
    private static final Pattern SELF_INTRO = Pattern.compile(
            "^(?:hola[!,.: ]+)?(?:mi nombre es salve|soy salve|como salve)\\b");

    private static final Pattern SELF_PROSE = Pattern.compile(
            "\\b(?:mi|mis|me|yo|soy|tengo|puedo|guardo|aprendo|experimento|siento|quiero|conecto)\\b");
    private static final java.util.Set<String> COMMON_WORDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "a","al","de","del","el","la","los","las","un","una","unos","unas","y","o","en","es","son","se",
            "que","por","para","como","donde","cuando","cual","quien","con","sin","este","esta","estos","estas",
            "eso","ese","esa","su","sus","tu","tus","mi","mis","me","yo","te","lo","le","si","no","salve",
            "responde","respuesta","pregunta","frase","texto","ejercicio","comprension","lectora","brevemente"));

    public static final String TEXT_EXERCISE_GUIDE =
            "Lee el fragmento y contesta primero la pregunta de USER_INPUT usando sus datos. "
            + "Respeta el formato solicitado. Si no se exige una única frase o dato, puedes añadir una observación pertinente después. "
            + "No sustituyas la respuesta por una presentación ni inventes datos; si el fragmento no permite responder, dilo.";
    public static final String TEXT_EXERCISE_REVIEW =
            "Tu respuesta anterior sólo fue una autopresentación ajena al ejercicio. Contesta primero la pregunta del fragmento actual.";

    public static final String TEXT_EXERCISE_ECHO_REVIEW =
            "La respuesta coincide con una anterior y no contiene términos del fragmento nuevo. Relee la pregunta actual y responde primero con sus propios datos.";

    /** The literal passage and question must both be present; an earlier-exercise follow-up is not isolated. */
    public static boolean currentTextExercise(String input) {
        String q = FastText.foldWords(input);
        Matcher frame = READING_FRAME.matcher(q);
        if (!frame.find() || q.length() > 1200) return false;
        int mark = q.lastIndexOf('?');
        if (mark <= frame.end()) return false;
        int questionStart = Math.max(q.lastIndexOf('¿', mark), q.lastIndexOf('.', mark));
        if (questionStart < frame.end()) return false; // no distinct passage/question boundary
        String question = q.substring(questionStart + 1, mark).trim();
        String passage = q.substring(frame.end(), questionStart).trim();
        return !passage.isEmpty() && passage.matches(".*[\\p{L}\\p{N}].*") && !question.isEmpty()
                && !PRIOR_QUESTION.matcher(question).find() && !SELF_QUESTION.matcher(question).find();
    }

    /** A complete but off-task identity greeting warrants one focused review, not a programmed answer. */
    public static boolean offTaskSelfIntroduction(String input, String answer) {
        if (!currentTextExercise(input) || answer == null) return false;
        String q = FastText.foldWords(input);
        String d = FastText.foldWords(answer);
        // A quotation explicitly in the passage is not an unsolicited self-introduction.
        if (q.contains("mi nombre es salve") || q.contains("soy salve") || q.contains("como salve,")) return false;
        if (!SELF_INTRO.matcher(d).find()) return false;
        // Conservative rejection only when ALL the prose is about the self and there is
        // no salient overlap with the actual passage/question. Overlap is not proof of
        // correctness; it prevents falsely rejecting a potentially relevant addition.
        Matcher frame = READING_FRAME.matcher(q);
        if (!frame.find()) return false;
        java.util.Set<String> passageWords = contentWords(q.substring(frame.end()));
        java.util.Set<String> answerWords = contentWords(d);
        answerWords.retainAll(passageWords);
        if (!answerWords.isEmpty()) return false;
        String[] parts = d.split("[.!?…]+");
        for (int i = 1; i < parts.length; i++) {
            if (!parts[i].trim().isEmpty() && !SELF_PROSE.matcher(parts[i]).find()) return false;
        }
        return true;
    }

    /** A literal repeat with no salient current-text terms is a narrowly evidenced echo, not a
     * semantic correctness verdict. Single-word answers and shared information are not penalized. */
    public static String textExerciseProblem(String input, String answer, List<String> recentReplies) {
        if (offTaskSelfIntroduction(input, answer)) return TEXT_EXERCISE_REVIEW;
        if (!currentTextExercise(input) || answer == null || recentReplies == null) return null;
        String q = FastText.foldWords(input);
        Matcher frame = READING_FRAME.matcher(q);
        if (!frame.find()) return null;
        String d = FastText.foldWords(answer);
        java.util.Set<String> replyWords = contentWords(d);
        if (replyWords.size() < 2) return null; // yes/no, names, colours or a short value may legitimately repeat
        java.util.Set<String> passageWords = contentWords(q.substring(frame.end()));
        replyWords.retainAll(passageWords);
        if (!replyWords.isEmpty()) return null;
        for (String earlier : recentReplies) {
            if (earlier != null && d.equals(FastText.foldWords(earlier))) return TEXT_EXERCISE_ECHO_REVIEW;
        }
        return null;
    }

    private static java.util.Set<String> contentWords(String text) {
        java.util.Set<String> words = new java.util.HashSet<>();
        for (String word : text.split("[^\\p{L}\\p{N}]+"))
            if (word.length() > 1 && !COMMON_WORDS.contains(word)) words.add(word);
        return words;
    }

    private static int count(String key) {
        Matcher m = COUNT.matcher(key);
        if (!m.find()) {
            m = EXPLICIT_COUNT.matcher(key);
            if (!m.find() || NON_ITEMS.matcher(m.group(2)).matches()) {
                m = COUNT_PARTITIVE_PRONOUN.matcher(key);
                if (!m.find()) return 0;
            }
        }
        // A later range describing context is not an alternative to the requested count.
        Matcher range = COUNT_RANGE.matcher(key);
        while (range.find()) {
            if (range.start() <= m.start(1) && m.end(1) <= range.end()) return 0;
        }
        switch (m.group(1)) {
            case "dos": case "two": return 2;
            case "tres": case "three": return 3;
            case "cuatro": case "four": return 4;
            case "cinco": case "five": return 5;
            default: return Integer.parseInt(m.group(1));
        }
    }

    /** A bare, single-clause intro ending in a colon supplies no requested items. This
     * is only a trigger for a bounded model review, not a proof of semantic correctness. */
    static boolean countedIntroOnly(int count, String answer) {
        if (count < 2 || answer == null) return false;
        String t = answer.trim();
        return t.length() <= 160 && t.endsWith(":") && t.indexOf(':') == t.length()-1
                && !t.contains("\n") && !t.contains(";") && !t.matches("(?s).*[.!?]\\s+\\S.*");
    }

    public static boolean unfinished(String answer) {
        if (answer == null) return false;
        String t = answer.trim();
        return END.matcher(t).find() && (t.endsWith("…") || t.endsWith("..")
                || t.matches("(?s).*(?:^|\\s)1[.)]\\s+\\S.*\\s[2-9][.)]"));
    }

    public static boolean independent(String input) {
        String q = FastText.foldWords(input);
        if (currentTextExercise(input) || freshScenario(input)) return true;
        return q.matches(".*\\b(tengo|hay|si tengo|imagina que|supongamos que|un tren|en una isla)\\b.*")
                && q.matches(".*\\b(cuant[oa]s?|suman|monedas|probabilidad|acertijo|velocidad|kilometros)\\b.*")
                && !q.matches(".*\\b(antes|anterior|recuerdas|dijiste|mismo|otra vez)\\b.*");
    }

    /** A self-contained analytical example is not a request to recall an old story. */
    public static boolean freshScenario(String input) {
        String q=FastText.foldWords(input);
        if (currentTextExercise(input) && FICTIONAL_READING.matcher(q).find()) return true;
        return q.matches("^(en un(?:a)? (?:cuento|historia|ejemplo|situacion|escenario) (?:fictici[oa]|hipotetic[oa]|imaginari[oa])|imagina (?:un|una) personaje|supongamos (?:un|una) (?:caso|ejemplo|situacion))\\b.*")
                && q.matches(".*\\b(explica|explicame|distingue|distinguir|distinguimos|como|que diferencia|dime|describe|analiza|clasifica)\\b.*")
                && !q.matches(".*\\b(anterior|antes|recuerdas|recuerda|continua|continuemos|otra vez|mismo|misma|habiamos|dijiste|recordabas)\\b.*");
    }

    private static int pendingIndex(String input, List<ChatMessage> history) {
        if (input == null || history == null || history.isEmpty()) return -1;
        Matcher next = NEXT.matcher(input.trim());
        if (!next.matches()) return -1;
        int i = history.size()-1;
        if (history.get(i).getRole() == ChatMessage.Role.USER && input.equals(history.get(i).getContent())) i--;
        if (i < 0 || history.get(i).getRole() != ChatMessage.Role.ASSISTANT) return -1;
        String t = history.get(i).getContent().trim();
        Matcher end = END.matcher(t);
        return unfinished(t) && end.find() && next.group(1).equals(end.group(1)) ? i : -1;
    }

    /** Acorta solo la copia enviada al modelo. El turno real y los permisos quedan intactos. */
    public static List<ChatMessage> historyForPrompt(String input, List<ChatMessage> history) {
        // Leave the actual conversation intact. Only omit unrelated prompt history in a new analytical case.
        if (currentTextExercise(input) || freshScenario(input)) return java.util.Collections.emptyList();
        int i = pendingIndex(input,history);
        if (i < 1 || history.get(i-1).getRole() != ChatMessage.Role.USER) return history;
        ChatMessage answer = history.get(i);
        String t = answer.getContent();
        if (t.length() <= 360) return history;
        int left = t.offsetByCodePoints(0, 60);
        int right = t.offsetByCodePoints(t.length(), -110);
        String clipped = t.substring(0,left) + " […] " + t.substring(right);
        java.util.ArrayList<ChatMessage> copy = new java.util.ArrayList<>(history);
        copy.set(i, new ChatMessage(answer.getRole(),clipped,answer.getTimestamp()));
        return copy;
    }

    private static boolean reflection(String q) {
        return q.matches(".*\\b(tus (propias )?(limitaciones|errores|fallos)|te equivocaste|sobre ti misma|tu desempeno|que has descubierto de ti)\\b.*");
    }

    /** Recheck a bounded window. Only the calculator's result, never raw history, becomes a hint. */
    private static String observedMismatch(List<ChatMessage> history) {
        if (history == null) return "";
        for (int i = history.size()-1; i >= Math.max(1, history.size()-16); i--) {
            ChatMessage a = history.get(i), u = history.get(i-1);
            if (a.getRole() != ChatMessage.Role.ASSISTANT || u.getRole() != ChatMessage.Role.USER) continue;
            String answer = a.getContent();
            if (answer == null || answer.length() > 2000) continue;
            salve.core.reasoning.ExactCalculator.Result r = salve.core.reasoning.MathGrounding.requested(u.getContent());
            if (r != null && salve.core.reasoning.MathGrounding.problem(u.getContent(), answer) != null)
                return " En un turno previo faltó el resultado o hubo una igualdad incorrecta. Comprobación local: "
                        + r.expression + " = " + r.spanish() + ". ";
        }
        return "";
    }

    public static String guide(String input, List<ChatMessage> history) {
        if (input == null) return "";
        if (currentTextExercise(input)) return TEXT_EXERCISE_GUIDE + "\n";
        String q = FastText.foldWords(input);
        StringBuilder b = new StringBuilder();
        int pending = pendingIndex(input, history);
        if (pending >= 0) {
            Matcher next = NEXT.matcher(input.trim());
            if (next.matches()) b.append("Retoma desde el punto ").append(next.group(1))
                .append(" de la lista pendiente. Usa la petición anterior del historial, sin repetir el inicio ni ejecutar acciones. ");
        }
        int n = count(q);
        if (n > 0) {
            if (COUNT.matcher(q).find()) b.append("Entrega los ").append(n).append(" apartados numerados, una frase concreta por punto antes de ampliar. ");
            else b.append("Entrega los ").append(n).append(" elementos concretos; respeta el formato solicitado y, si no hay uno, numéralos brevemente. ");
        }
        if (q.contains("sin que") && q.contains("aprendido"))
            b.append("Distingue observaciones e inferencias, con un ejemplo y una posible interpretación alternativa. ");
        if (q.contains("desconoces") && q.contains("dedujiste"))
            b.append("Separa dato enseñado, deducción y dato ausente con ejemplos. ");
        if (q.contains("sin internet") || q.contains("desaparece internet"))
            b.append("Explica una prueba local y cómo aprenderías del resultado sin depender de servicios remotos. ");
        if (freshScenario(input)) b.append("Caso nuevo: responde a los personajes y datos de USER_INPUT, no reutilices una respuesta de otra historia. Distingue ficción de hechos de la conversación. Habla de ti en primera persona y de quien te escribe en segunda. ");
        else if (independent(input)) b.append("Problema nuevo. Usa solo los datos actuales. Comprueba cuantificadores y verifica la solución. ");
        if (SELF.matcher(q).find()) b.append("Habla como Salve en primera persona. Distingue mi propuesta, lo que me dijeron y acciones con recibo. ");
        if (q.contains("objetivo") && q.contains("24 horas"))
            b.append("Planifica por horas. No presentes como hecho un plan que solo te pidieron diseñar. ");
        if (q.contains("experimento") || q.contains("comprobarias") || q.contains("demostrarias"))
            b.append("Incluye hipótesis, prueba, comparación inicial, métrica y criterio de fracaso. Marca el plan como futuro. ");
        if (reflection(q) || q.contains("cuestiones") || q.contains("mis ideas") || q.contains("de esta conversacion")) {
            b.append("Cita un ejemplo real del diálogo y quién lo dijo. Una hipótesis no expresa necesariamente la opinión del usuario. "
                    + "Distingue lo ocurrido del cambio propuesto y cómo comprobarlo. Si falta evidencia, dilo. ");
            if (reflection(q)) b.append(observedMismatch(history));
        }
        if (q.matches(".*\\b(inventa|disena|propone|propon|modificarias|experimento|mejorarias|sin internet|desaparece internet|relacion profunda)\\b.*"))
            b.append("Considera dos mecanismos diferentes. Elige uno que cumpla las restricciones, muestra un ejemplo funcional y una prueba de fallo. "
                    + "Distingue ficción, metas y mediciones reales. Comprueba qué pasaría si falta la fuente principal. ");
        if (q.matches(".*\\b(ayer|manana|anteayer|pasado manana|miente|mentira|dice la verdad)\\b.*")
                && q.matches(".*\\b(si|deduce|logica|que dia|supongamos)\\b.*"))
            b.append("Comprueba cada alternativa contra todas las condiciones. Si varias son posibles, indícalas. Usa hoy como día cero. ");
        if (q.contains("palabra") && q.contains("invent") && q.contains("significado"))
            b.append("Si propones una palabra nueva usa «Término» significa definición. No afirmes que la guardaste. ");
        return b.length() == 0 ? "" : b.append('\n').toString();
    }

    static String problem(String input, String answer) {
        if (offTaskSelfIntroduction(input, answer)) return TEXT_EXERCISE_REVIEW;
        String q = FastText.foldWords(input);
        int n = count(q);
        String d = FastText.foldWords(answer);
        // In a fresh analytical scenario, addressing the other speaker as the assistant's
        // own name is a role inversion; quotations and explicit dialogue are not rewritten.
        if (freshScenario(input) && !d.contains("dijo") && !d.contains("dice") && !answer.matches("(?s).*[«“\"].*")
                && d.matches("(?s).*\\btu\\s*,?\\s+salve\\s*,?\\s+(?:eres|tienes|ejecutas|procesas|puedes)\\b.*")
                && !q.matches("(?s).*\\btu\\s*,?\\s+salve\\b.*"))
            return "intercambiaste los roles: responde como Salve, en primera persona; no atribuyas tu identidad al interlocutor";
        if (reflection(q) && (d.contains("investiga por tu cuenta") ||
                d.matches(".*\\b(tus propias limitaciones|tu capacidad para|tus propios errores)\\b.*")))
            return "revisa un fallo tuyo con un ejemplo de esta conversación y conserva los roles";
        if (q.contains("mis ideas") && d.contains("si asumes"))
            return "localiza una afirmación real del usuario antes de cuestionarla o reconoce que te falta";
        if (countedIntroOnly(n, answer)) return "anunciaste los elementos pero no diste ninguno. Responde con los " + n + " elementos concretos solicitados, sin repetir la introducción";
        if (unfinished(answer)) return "la respuesta acaba al abrir un punto. Completa la lista de forma breve";
        if (n > 0 && answer.matches("(?s).*(?:^|\\s)1[.)]\\s+.*")
                && !answer.matches("(?s).*(?:^|\\s)" + n + "[.)]\\s+\\S.*"))
            return "faltan apartados, entrega los " + n + " numerados y breves";
        if (SELF.matcher(q).find() && FastText.foldWords(answer).matches(".*\\b(tu funcionamiento|tu memoria|tus capacidades|tu propio codigo|tu objetivo anterior)\\b.*"))
            return "se han intercambiado los interlocutores. Describe tu propia capacidad en primera persona";
        if (q.contains("inventa") && q.contains("palabra") && q.contains("significado")
                && !FastText.foldWords(answer).contains("significa"))
            return "propón una palabra y su significado explícito";
        if (q.contains("ejemplos de esta conversacion") && !answer.matches("(?s).*[«“\"].*")
                && !FastText.foldWords(answer).matches(".*(preguntaste|te dije|respondi|dijiste|cuando me|me pediste|no puedo comprobar).*"))
            return "falta un ejemplo real del diálogo. Cita un turno o admite que no puedes recuperarlo";
        if (q.contains("experimento") && !FastText.foldWords(answer).matches(".*\\b(prueba|medir\\w*|compar\\w*|experimento|hipotesis)\\b.*"))
            return "falta un experimento concreto con una medida y un criterio de éxito";
        return null;
    }
}
