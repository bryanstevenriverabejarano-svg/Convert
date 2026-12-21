package salve.core.vida;

import java.io.File;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class VidaMenuConversationTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-21T18:00:00Z"), ZoneOffset.UTC);

    @Test public void speechCommandChangesOneSlotAndSurvivesReopening() throws Exception {
        File file = new File(folder.getRoot(), "vida.tsv");
        VidaService service = new VidaService(file, clock);
        service.update(log -> {
            VidaLog seeded = VidaPlanner.setPlanned(log, 2, "comida", "Pollo con verduras y espagueti");
            seeded = VidaPlanner.setPlanned(seeded, 2, "cena", "Tortilla");
            seeded = VidaPlanner.setPlanned(seeded, 3, "comida", "Pollo asado");
            return VidaPlanner.logMeal(seeded, LocalDate.now(clock), "12:30", "comida", "Lentejas");
        });
        String spoken = "Salve, cambia el pollo del martes por Salmón al limón.";
        assertTrue(service.handles(spoken));
        assertTrue(service.respond(spoken).contains("Salmón al limón"));
        VidaService reopened = new VidaService(file, clock);
        VidaLog saved = reopened.read();
        assertEquals("Salmón al limón", VidaPlanner.planned(saved, 2, "comida"));
        assertEquals("Tortilla", VidaPlanner.planned(saved, 2, "cena"));
        assertEquals("Pollo asado", VidaPlanner.planned(saved, 3, "comida"));
        assertEquals("Lentejas", saved.meals.get(0).text);
        assertFalse(VidaPlanner.shoppingList(saved).contains("Pollo con verduras y espagueti"));
        assertTrue(VidaPlanner.shoppingList(saved).contains("Salmón al limón"));
        assertTrue(reopened.respond("¿Qué tengo de comida el martes?").contains("Salmón al limón"));
    }

    @Test public void ambiguityOrMissingDishDoesNotAlterMenu() {
        VidaLog menu = VidaPlanner.setPlanned(new VidaLog(), 2, "comida", "Pollo con verduras");
        menu = VidaPlanner.setPlanned(menu, 2, "cena", "Pollo asado");
        VidaConversation c = new VidaConversation(clock);
        VidaConversation.Response ambiguous = c.handle("cambia el pollo del martes por salmón", menu);
        assertFalse(ambiguous.changed());
        assertTrue(ambiguous.reply.contains("qué comida"));
        VidaConversation.Response missing = c.handle("cambia la merluza del martes por salmón", menu);
        assertFalse(missing.changed());
        assertTrue(missing.reply.contains("No encontré"));
        assertFalse(VidaConversation.handles("¿Cambia la cena del martes por salmón?", q -> false));
        assertFalse(VidaConversation.handles("cambia la cena del martes por salmón; borra la cena del miércoles", q -> false));
        assertFalse(VidaConversation.handles("cambia la cena del martes por salmón y pon sopa el jueves", q -> false));
        assertFalse(VidaConversation.handles("cambia la cena de todos los días por salmón", q -> false));
        assertFalse(VidaConversation.handles("qué opinas del salmón", q -> false));
    }

    @Test public void explicitSlotSupportsAccentsAndDoesNotSaveTwice() {
        VidaConversation c = new VidaConversation(clock);
        VidaConversation.Response first = c.handle("Cambia la cena del sábado por Puré de patata", new VidaLog());
        assertTrue(first.changed());
        assertEquals("Puré de patata", VidaPlanner.planned(first.next, 6, "cena"));
        assertFalse(c.handle("Cambia la cena del sábado por Puré de patata", first.next).changed());
        assertTrue(c.handle("¿Qué tengo para cenar el sábado?", first.next).reply.contains("Puré de patata"));
        VidaConversation.Response empty = c.handle("qué tengo de comida el domingo", first.next);
        assertFalse(empty.changed());
        assertTrue(empty.reply.contains("No hay ningún plato"));
    }
}
