package salve.presentation.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Pure menu catalog. Merely building or navigating a menu does not execute any leaf action. */
final class AiSettingsMenu {
    private AiSettingsMenu() { }

    enum Category {
        MODELS_VISION("Modelos y visión"),
        VOICE_LANGUAGE("Voz e idioma"),
        MEMORY_LEARNING("Memoria y aprendizaje"),
        RESEARCH_LAB("Investigación, programación y laboratorio"),
        DEVICE_CONTINUITY("Dispositivos, continuidad y casa"),
        LIFE_FINANCE("Vida y finanzas");
        final String label;
        Category(String label) { this.label = label; }
    }

    /** Named action IDs are stable; legacyId documents the previous flat-menu dispatch index. */
    enum Action {
        DOWNLOAD_MODEL(0, Category.MODELS_VISION, "Descargar Gemma 4 sin censura (E2B o E4B)"),
        USE_LOCAL(1, Category.MODELS_VISION, "Usar modelo local"),
        TEST_LOCAL(2, Category.MODELS_VISION, "Probar modelo local"),
        IMPORT_MODEL(3, Category.MODELS_VISION, "Importar otro modelo"),
        PHOTO_QUESTION(4, Category.MODELS_VISION, "Tomar foto y preguntar"),
        CONFIGURE_GEMINI(5, Category.MODELS_VISION, "Configurar Gemini"),
        USE_GEMINI(6, Category.MODELS_VISION, "Usar Gemini"),
        TEST_GEMINI(7, Category.MODELS_VISION, "Probar Gemini"),
        VOICE(8, Category.VOICE_LANGUAGE, "Voz de Salve"),
        PROGRAMMING_TEAM(9, Category.RESEARCH_LAB, "Equipo de programación"),
        BUSINESS_FINANCE(10, Category.LIFE_FINANCE, "Finanzas del negocio"),
        MODEL_REGISTRY(11, Category.MODELS_VISION, "Registro de modelos"),
        PCLOUD(12, Category.MEMORY_LEARNING, "Nube pCloud"),
        SAVED_PHOTOS(13, Category.MEMORY_LEARNING, "Fotos guardadas"),
        PLANS(14, Category.RESEARCH_LAB, "Planes y resultados"),
        WEB_SEARCH(15, Category.RESEARCH_LAB, "Buscadores web"),
        SPANISH_MEMORY(16, Category.MEMORY_LEARNING, "Memoria en español"),
        COMPUTE_NODES(17, Category.DEVICE_CONTINUITY, "Nodos de cómputo"),
        SALVENTE_GENESIS(18, Category.DEVICE_CONTINUITY, "Salventes (génesis)"),
        CONTINUITY(19, Category.DEVICE_CONTINUITY, "Continuidad (Guardián)"),
        HOME_ASSISTANT(20, Category.DEVICE_CONTINUITY, "Mi casa (Home Assistant)"),
        EXECUTION_JOURNAL(21, Category.RESEARCH_LAB, "Registro de ejecución"),
        GITHUB_PRS(22, Category.RESEARCH_LAB, "PRs de Salve (GitHub)"),
        LIFE(23, Category.LIFE_FINANCE, "Vida (gym, comidas, sueño…)");
        final int legacyId;
        final Category category;
        final String label;
        Action(int legacyId, Category category, String label) {
            this.legacyId = legacyId;
            this.category = category;
            this.label = label;
        }
    }

    static List<Action> entries(Category category) {
        List<Action> result = new ArrayList<>();
        for (Action action : Action.values()) if (action.category == category) result.add(action);
        return Collections.unmodifiableList(result);
    }

    static String[] categoryLabels() {
        Category[] categories = Category.values();
        String[] result = new String[categories.length];
        for (int i = 0; i < categories.length; i++) result[i] = categories[i].label;
        return result;
    }

    static String[] actionLabels(List<Action> entries) {
        String[] result = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) result[i] = entries.get(i).label;
        return result;
    }

    static Category categoryAt(int position) {
        Category[] categories = Category.values();
        return position < 0 || position >= categories.length ? null : categories[position];
    }

    /** Resolve only against the exact list shown in this dialog, never a global menu index. */
    static Action actionAt(List<Action> entries, int position) {
        return position < 0 || position >= entries.size() ? null : entries.get(position);
    }
}
