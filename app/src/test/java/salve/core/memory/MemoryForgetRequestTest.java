package salve.core.memory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class MemoryForgetRequestTest {
    @Test
    public void parsesKnownProfileCategories() {
        assertEquals("name", MemoryForgetRequest.parse("Olvida mi nombre").getCategory());
        assertEquals("residence", MemoryForgetRequest.parse("Borra dónde vivo").getCategory());
        assertEquals("preference_respuestas",
                MemoryForgetRequest.parse("Elimina mi preferencia sobre respuestas").getCategory());
    }

    @Test
    public void rejectsBroadOrUnknownDeletion() {
        assertNull(MemoryForgetRequest.parse("Olvida todo"));
        assertNull(MemoryForgetRequest.parse("Borra aquello"));
        assertTrue(MemoryForgetRequest.looksLikeForgetCommand("Olvida todo"));
        assertFalse(MemoryForgetRequest.looksLikeForgetCommand("Elimina una misión terminada"));
    }

    @Test public void ambiguousSubjectsNeverDeleteAnOwnerCategory() {
        assertNull(MemoryForgetRequest.parse("Olvida el nombre del perro"));
        assertNull(MemoryForgetRequest.parse("Olvida mi nombre y mi trabajo"));
        assertNull(MemoryForgetRequest.parse("Borra el trabajo de mi hermana"));
        assertNull(MemoryForgetRequest.parse("Olvida mi preferencia sobre respuestas y café"));
        assertEquals("preference_salir", MemoryForgetRequest.parse("Olvida mi preferencia sobre no salir").getCategory());
    }

    @Test public void ownNameNeverDeletesTheSpeakersName() {
        assertEquals("self_name", MemoryForgetRequest.parse("Olvida tu nombre").getCategory());
        assertEquals("name", MemoryForgetRequest.parse("Olvida mi nombre").getCategory());
        assertNull(MemoryForgetRequest.parse("Olvida tu nombre y mi nombre"));
    }

    @Test public void questionAndControlTextDoNotPrepareDeletion() {
        assertNull(MemoryForgetRequest.parse("Olvida mi nombre?"));
        assertNull(MemoryForgetRequest.parse("Olvida mi nombre\n"));
        assertNull(MemoryForgetRequest.parse("Olvida mi preferencia sobre respuestas?"));
    }

}
