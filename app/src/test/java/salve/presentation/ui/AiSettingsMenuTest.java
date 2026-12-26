package salve.presentation.ui;

import org.junit.Test;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;
import static salve.presentation.ui.AiSettingsMenu.Action.*;
import static salve.presentation.ui.AiSettingsMenu.Category.*;

public class AiSettingsMenuTest {
    @Test public void coversExactly24OriginalRoutesWithoutDuplicatesOrHiddenLeaves() {
        EnumSet<AiSettingsMenu.Action> seen = EnumSet.noneOf(AiSettingsMenu.Action.class);
        Set<Integer> ids = new HashSet<>();
        for (AiSettingsMenu.Category category : AiSettingsMenu.Category.values()) {
            List<AiSettingsMenu.Action> entries = AiSettingsMenu.entries(category);
            assertFalse(entries.isEmpty());
            String[] labels = AiSettingsMenu.actionLabels(entries);
            for (int i = 0; i < entries.size(); i++) {
                AiSettingsMenu.Action action = AiSettingsMenu.actionAt(entries, i);
                assertSame(category, action.category);
                assertEquals(action.label, labels[i]);
                assertTrue(seen.add(action));
                assertTrue(ids.add(action.legacyId));
            }
        }
        assertEquals(24, seen.size());
        assertEquals(EnumSet.allOf(AiSettingsMenu.Action.class), seen);
        for (int i = 0; i < 24; i++) assertTrue(ids.contains(i));
    }

    @Test public void legacyIndexAndLabelStillIdentifyTheSameAction() {
        AiSettingsMenu.Action[] expected = {
            DOWNLOAD_MODEL,
            USE_LOCAL,
            TEST_LOCAL,
            IMPORT_MODEL,
            PHOTO_QUESTION,
            CONFIGURE_GEMINI,
            USE_GEMINI,
            TEST_GEMINI,
            VOICE,
            PROGRAMMING_TEAM,
            BUSINESS_FINANCE,
            MODEL_REGISTRY,
            PCLOUD,
            SAVED_PHOTOS,
            PLANS,
            WEB_SEARCH,
            SPANISH_MEMORY,
            COMPUTE_NODES,
            SALVENTE_GENESIS,
            CONTINUITY,
            HOME_ASSISTANT,
            EXECUTION_JOURNAL,
            GITHUB_PRS,
            LIFE};
        String[] oldLabels = {
            "Descargar Gemma 4 sin censura (E2B o E4B)",
            "Usar modelo local",
            "Probar modelo local",
            "Importar otro modelo",
            "Tomar foto y preguntar",
            "Configurar Gemini",
            "Usar Gemini",
            "Probar Gemini",
            "Voz de Salve",
            "Equipo de programación",
            "Finanzas del negocio",
            "Registro de modelos",
            "Nube pCloud",
            "Fotos guardadas",
            "Planes y resultados",
            "Buscadores web",
            "Memoria en español",
            "Nodos de cómputo",
            "Salventes (génesis)",
            "Continuidad (Guardián)",
            "Mi casa (Home Assistant)",
            "Registro de ejecución",
            "PRs de Salve (GitHub)",
            "Vida (gym, comidas, sueño…)"};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(i, expected[i].legacyId);
            assertEquals(oldLabels[i], expected[i].label);
        }
    }

    @Test public void nestedPositionResolvesWithinThatCategoryNotFlatIndex() {
        assertSame(VOICE, AiSettingsMenu.actionAt(AiSettingsMenu.entries(VOICE_LANGUAGE), 0));
        assertSame(BUSINESS_FINANCE, AiSettingsMenu.actionAt(AiSettingsMenu.entries(LIFE_FINANCE), 0));
        assertSame(PCLOUD, AiSettingsMenu.actionAt(AiSettingsMenu.entries(MEMORY_LEARNING), 0));
        assertSame(PROGRAMMING_TEAM, AiSettingsMenu.actionAt(AiSettingsMenu.entries(RESEARCH_LAB), 0));
        assertSame(COMPUTE_NODES, AiSettingsMenu.actionAt(AiSettingsMenu.entries(DEVICE_CONTINUITY), 0));
        assertSame(DOWNLOAD_MODEL, AiSettingsMenu.actionAt(AiSettingsMenu.entries(MODELS_VISION), 0));
    }

    @Test public void invalidOrCancelledSelectionProducesNoAction() {
        assertNull(AiSettingsMenu.categoryAt(-1));
        assertNull(AiSettingsMenu.categoryAt(6));
        assertNull(AiSettingsMenu.actionAt(AiSettingsMenu.entries(VOICE_LANGUAGE), -1));
        assertNull(AiSettingsMenu.actionAt(AiSettingsMenu.entries(VOICE_LANGUAGE), 1));
        String[] labels = AiSettingsMenu.categoryLabels();
        assertEquals(6, labels.length);
        for (int i = 0; i < labels.length; i++) {
            assertEquals(labels[i], AiSettingsMenu.categoryAt(i).label);
        }
    }
}
