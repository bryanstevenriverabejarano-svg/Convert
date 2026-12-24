package salve.core.tools;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import salve.core.text.FastText;

/** Only explicit commands change the device or avatar; discussion about them remains conversation. */
public final class AssistantControlCommand {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("(?iu)^salve[, ]+");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[.!¡¿?]+$");

    public enum Type { DEVICES, FINANCES, GYM, VIDA, ROOM, PLANS, SALVENTES, CONTINUITY, HOME,
        WALK, BED, HIDE_BED, SLEEP, WAKE, PAJAMAS, DAY,
        LIST_RECIPES, CANCEL_RECIPE, LEARN_RECIPE, RUN_RECIPE, DELETE_RECIPE }
    public final Type type;
    public final String argument;
    private AssistantControlCommand(Type type, String argument) { this.type = type; this.argument = argument; }

    public static AssistantControlCommand parse(String input) {
        if (input == null || input.length()>4000 || input.codePoints().anyMatch(c ->
                Character.isISOControl(c)||Character.getType(c)==Character.FORMAT)) return null;
        String raw=input.trim();
        if(raw.startsWith("¿")||raw.endsWith("?")||raw.startsWith("\"")||raw.startsWith("«")||
                raw.startsWith("“")||raw.startsWith("'")||raw.startsWith("`")) return null;
        String original = REGEX_1.matcher(input.trim()).replaceFirst("");
        String normalized = REGEX_2.matcher(FastText.stripMarks(Normalizer.normalize(original, Normalizer.Form.NFD)).toLowerCase(Locale.ROOT)).replaceAll("").trim();
        Type type;
        switch (normalized) {
            case "abre finanzas": case "abrir finanzas": case "finanzas de mi negocio": type = Type.FINANCES; break;
            case "abre el gym": case "abre gym": case "abre mi gym": case "modo gym": case "empieza entreno":
            case "empezar entreno": case "empieza el entreno": case "abre el gimnasio": type = Type.GYM; break;
            case "abre vida": case "abre mi vida": case "abre el modulo vida": case "abre el modulo de vida":
            case "abre mis habitos": case "abre mis comidas": case "abre mi horario": case "abre mis objetivos": type = Type.VIDA; break;
            case "mi movil": case "control del movil": case "abre el panel de dispositivos":
            case "mis dispositivos": type = Type.DEVICES; break; // «abre WhatsApp» ya abre la propia app (AppActionCommand)
            case "abre tu habitacion": case "abrir habitacion": case "cambia tu ropa":
            case "evoluciona visualmente": type = Type.ROOM; break;
            case "abre planes": case "abre tus planes": case "abre mis planes":
            case "abre planes y resultados": case "muestra mis planes": type = Type.PLANS; break;
            case "abre salventes": case "abre tus salventes": case "abre genesis de salventes":
            case "abre la genesis de salventes": type = Type.SALVENTES; break;
            case "abre continuidad": case "abre tu continuidad": case "abre guardian":
            case "abre el guardian": type = Type.CONTINUITY; break;
            case "abre mi casa": case "abre el panel de casa": case "abre home assistant":
            case "abre hogar": type = Type.HOME; break;
            case "camina": case "camina por la pantalla": type = Type.WALK; break;
            case "cama": case "muestra la cama": case "muestra tu cama":
            case "crea una cama": case "crea tu cama": type = Type.BED; break;
            case "guarda la cama": case "oculta la cama": case "quita la cama": type = Type.HIDE_BED; break;
            case "acuestate": case "vete a dormir": case "duerme":
            case "ve a dormir": case "quiero que duermas": type = Type.SLEEP; break;
            case "despierta": case "levantate": type = Type.WAKE; break;
            case "ponte el pijama": case "ponte pijama": type = Type.PAJAMAS; break;
            case "ponte ropa de dia": type = Type.DAY; break;
            case "mis herramientas": case "lista tus rutinas": type = Type.LIST_RECIPES; break;
            case "cancelar rutina": case "cancela la rutina": type = Type.CANCEL_RECIPE; break;
            default: return recipeCommand(original);
        }
        return new AssistantControlCommand(type, "");
    }

    private static AssistantControlCommand recipeCommand(String original) {
        String[] patterns = {"(?:aprende la rutina|crea una herramienta virtual|forja una herramienta para)",
                "(?:ejecuta tu rutina|usa tu habilidad|ejecuta la herramienta)",
                "(?:elimina la rutina|borra la herramienta)"};
        Type[] types = {Type.LEARN_RECIPE, Type.RUN_RECIPE, Type.DELETE_RECIPE};
        for (int i = 0; i < patterns.length; i++) {
            Matcher match = Pattern.compile("^" + patterns[i] + "\\s+(.+)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                    .matcher(original);
            if (match.matches()) return new AssistantControlCommand(types[i], match.group(1).trim());
        }
        return null;
    }
}
