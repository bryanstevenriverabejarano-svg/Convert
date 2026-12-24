package salve.data.salvente;

import org.junit.Test;
import static org.junit.Assert.*;

public class SalventeConvertersTest {
    @Test public void corruptTraitsAreRejectedRatherThanDefaulted() {
        assertThrows(IllegalArgumentException.class, () -> SalventeConverters.traitsFromJson("{broken"));
        assertThrows(IllegalArgumentException.class, () -> SalventeConverters.traitsFromJson("{\"curiosidad\":100}"));
        assertThrows(IllegalArgumentException.class, () -> SalventeConverters.traitsFromJson("{\"curiosidad\":\"0.5\"}"));
        assertThrows(IllegalArgumentException.class, () -> SalventeConverters.traitsFromJson("{\"unknown\":0.5}"));
        assertEquals(0.5, SalventeConverters.traitsFromJson("{\"curiosidad\":0.5}").get("curiosidad"), 0.0001);
    }

    @Test public void corruptCapabilitiesAreRejectedRatherThanGranted() {
        assertThrows(IllegalArgumentException.class, () -> SalventeConverters.listFromJson("[\"unknown\"]"));
        assertThrows(IllegalArgumentException.class, () -> SalventeConverters.listFromJson("[9]"));
        assertThrows(IllegalArgumentException.class, () -> SalventeConverters.listFromJson("{}"));
        assertThrows(IllegalArgumentException.class, () -> SalventeConverters.listFromJson("null"));
    }
}
