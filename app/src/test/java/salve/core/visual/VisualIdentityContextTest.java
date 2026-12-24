package salve.core.visual;

import org.junit.Test;
import static org.junit.Assert.*;

public class VisualIdentityContextTest {
    @Test public void selfProfileRequiresExplicitNameRelationshipAndPosition() {
        assertTrue(VisualMemoryRecord.create("Foto", "Bryan", "yo", "única persona", true).identifiesUser());
        assertFalse(VisualMemoryRecord.create("Soy yo", "", "yo", "única persona", true).identifiesUser());
        assertFalse(VisualMemoryRecord.create("Foto", "Diego", "hermano", "izquierda", true).identifiesUser());
        assertTrue(VisualMemoryRecord.create("Foto", "Bryan", "Yo mismo( tu creador)", "centro", true).identifiesUser());
        assertTrue(VisualMemoryRecord.create("Foto", "Bryan", "Yo mismo( tu creador)", "centro", true)
                .promptContext().contains("segunda persona"));
        assertFalse(VisualMemoryRecord.create("Foto", "Diego", "hermano", "izquierda", true)
                .promptContext().contains("segunda persona"));
        assertFalse(VisualMemoryRecord.create("Foto", "Ana", "yo y mi hermana", "izquierda", true).showsInterlocutor());
        assertFalse(VisualMemoryRecord.create("Foto", "Bryan", "yo", "", true).identifiesUser());
    }

    @Test public void textOnlyModelReceivesDeclaredIdentityWithoutClaimingPixelAccess() {
        VisualMemoryRecord photo = VisualMemoryRecord.create("Foto", "Bryan", "yo", "centro", true);
        assertTrue(photo.promptContext(false).contains("NO RECIBES PIXELES"));
        assertTrue(photo.promptContext(false).contains("Bryan"));
        assertFalse(photo.promptContext(false).contains("puedes volver a analizarla"));
        assertTrue(photo.promptContext(true).contains("puedes volver a analizarla"));
    }
    @Test public void negatedAndThirdPartyReferenceCannotBecomeSelfIdentity() {
        for (String relation : new String[]{"no soy tu creador", "amigo de tu creador", "hermano de tu creador", "yo y tu creador"}) {
            VisualMemoryRecord record = VisualMemoryRecord.create("Foto", "Fixture", relation, "centro", true);
            assertFalse(record.identifiesUser());
            assertFalse(record.promptContext(false).contains("segunda persona"));
        }
        assertFalse(VisualMemoryRecord.create("Foto", "Fixture", "yo", "", true).promptContext(false).contains("segunda persona"));
    }
    @Test public void implicitContextNeverClaimsPixelsAreAvailable() {
        VisualMemoryRecord record = VisualMemoryRecord.create("Foto", "Fixture", "yo", "centro", true);
        assertTrue(record.promptContext().contains("NO RECIBES PIXELES"));
    }
}
