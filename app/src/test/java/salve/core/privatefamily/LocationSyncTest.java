package salve.core.privatefamily;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class LocationSyncTest {
    private final Map<String, String> locations = new HashMap<>(), versions = new HashMap<>();
    private final Map<String, Long> received = new HashMap<>();
    private static final long NOW = 2_000_000_000L;

    private static JsonObject status(String version, String locationJson) {
        return JsonParser.parseString("{\"protocol\":1,\"available\":true,\"location_version\":\"" + version + "\",\"location\":"
                + locationJson + "}").getAsJsonObject();
    }
    private static String place(String city, String source, long at) {
        return "{\"latitude\":42.85,\"longitude\":-2.67,\"city\":\"" + city + "\",\"zone\":\"Casa\",\"source\":\"" + source
                + "\",\"captured_at\":" + at + ",\"accuracy_m\":8}";
    }

    @Test public void storesTheNodeLocationAndItsVersion() {
        assertTrue(LocationSync.apply(locations, versions, received, "pc", status("0123456789abcdef", place("Vitoria", "static", NOW)), NOW));
        assertEquals("0123456789abcdef", versions.get("pc"));
        PrivateLocation current = LocationSync.current(locations, "pc", NOW);
        assertEquals("Vitoria · Casa", LocationSync.place(current));
    }

    @Test public void unchangedAnswerCarriesNoCoordinatesAndChangesNothing() {
        LocationSync.apply(locations, versions, received, "pc", status("0123456789abcdef", place("Vitoria", "static", NOW)), NOW);
        String before = locations.get("pc");
        JsonObject same = JsonParser.parseString("{\"protocol\":1,\"available\":true,\"unchanged\":true,\"location_version\":\"0123456789abcdef\"}").getAsJsonObject();
        assertFalse(LocationSync.apply(locations, versions, received, "pc", same, NOW + 10));
        assertEquals(before, locations.get("pc"));
        JsonObject bogus = JsonParser.parseString("{\"protocol\":1,\"available\":true,\"unchanged\":true,\"location_version\":\"ffffffffffffffff\"}").getAsJsonObject();
        assertThrows(IllegalArgumentException.class, () -> LocationSync.apply(locations, versions, received, "pc", bogus, NOW));
    }

    @Test public void withdrawalRemovesCopyAndExpiredGpsIsNotDisplayed() {
        LocationSync.apply(locations, versions, received, "pc", status("0123456789abcdef", place("Vitoria", "static", NOW)), NOW);
        assertTrue(LocationSync.apply(locations, versions, received, "pc", status("none", "null"), NOW));
        assertNull(LocationSync.current(locations, "pc", NOW));
        assertEquals("none", versions.get("pc"));
        LocationSync.apply(locations, versions, received, "pc", status("aaaaaaaaaaaaaaaa", place("Bilbao", "gps", NOW + 1)), NOW + 1);
        assertNotNull(LocationSync.current(locations, "pc", NOW + 60));
        assertNull("un GPS caduca a los 15 min", LocationSync.current(locations, "pc", NOW + 902));
    }

    @Test public void invalidAnswersNeverTouchTheCopy() {
        for (String bad : new String[]{"{\"protocol\":2,\"available\":true}", "{\"protocol\":1,\"available\":false}",
                "{\"protocol\":1,\"available\":true,\"location_version\":\"<script>\"}"})
            assertThrows(bad, IllegalArgumentException.class,
                    () -> LocationSync.apply(locations, versions, received, "pc", JsonParser.parseString(bad).getAsJsonObject(), NOW));
        assertTrue(locations.isEmpty());
    }

    @Test public void incompleteOrMalformedWithdrawalAndStaleCapturePreserveCache() {
        LocationSync.apply(locations, versions, received, "pc", status("0123456789abcdef", place("Vitoria", "static", NOW)), NOW);
        String before = locations.get("pc");
        String[] invalid = {
            "{\"protocol\":1,\"available\":true,\"location_version\":\"none\"}",
            "{\"protocol\":1,\"available\":true,\"location\":null,\"location_version\":\"1234567890abcdef\"}",
            "{\"protocol\":1,\"available\":\"true\",\"location\":null,\"location_version\":\"none\"}",
            "{\"protocol\":1,\"available\":true,\"location_version\":\"0123456789abcdef\",\"unchanged\":true,\"location\":null}"
        };
        for(String bad : invalid) assertThrows(IllegalArgumentException.class, () -> LocationSync.apply(locations, versions, received,
                "pc", JsonParser.parseString(bad).getAsJsonObject(), NOW));
        assertThrows(IllegalArgumentException.class, () -> LocationSync.apply(locations, versions, received, "pc",
                status("aaaaaaaaaaaaaaaa", place("Antigua", "static", NOW-10)), NOW));
        assertEquals(before, locations.get("pc"));
        assertEquals("0123456789abcdef", versions.get("pc"));
        assertEquals(Long.valueOf(NOW), received.get("pc"));
    }

    @Test public void delayedResponseCannotReplaceNewerStateOrUndoWithdrawal() {
        LocationSync.apply(locations, versions, received, "pc", status("aaaaaaaaaaaaaaaa", place("A", "static", NOW)), NOW);
        LocationSync.RequestReceipt delayed = LocationSync.request(locations, versions, received, "pc");
        LocationSync.apply(locations, versions, received, "pc", status("bbbbbbbbbbbbbbbb", place("B", "static", NOW+1)), NOW+1);
        assertThrows(IllegalArgumentException.class, () -> LocationSync.apply(locations, versions, received, delayed,
                status("none", "null"), NOW+2));
        assertEquals("B · Casa", LocationSync.place(LocationSync.current(locations, "pc", NOW+2)));
        LocationSync.RequestReceipt beforeWithdrawal = LocationSync.request(locations, versions, received, "pc");
        assertTrue(LocationSync.apply(locations, versions, received, "pc", status("none", "null"), NOW+2));
        assertThrows(IllegalArgumentException.class, () -> LocationSync.apply(locations, versions, received, beforeWithdrawal,
                status("bbbbbbbbbbbbbbbb", place("B", "static", NOW+1)), NOW+3));
        assertNull(LocationSync.current(locations, "pc", NOW+3));
    }

    @Test public void withdrawalCannotBeUndoneByOldFixAndRollbackCannotWrite() {
        LocationSync.apply(locations, versions, received, "pc", status("aaaaaaaaaaaaaaaa", place("A", "gps", NOW)), NOW);
        LocationSync.apply(locations, versions, received, "pc", status("none", "null"), NOW+1);
        assertNull(locations.get("pc"));
        assertThrows(IllegalArgumentException.class, () -> LocationSync.apply(locations, versions, received, "pc",
                status("aaaaaaaaaaaaaaaa", place("A", "gps", NOW)), NOW+2));
        assertNull(locations.get("pc"));
        assertTrue(LocationSync.apply(locations, versions, received, "pc",
                status("bbbbbbbbbbbbbbbb", place("B", "gps", NOW+3)), NOW+3));
        assertThrows(IllegalArgumentException.class, () -> LocationSync.apply(locations, versions, received, "pc",
                status("cccccccccccccccc", place("Old", "static", NOW-200)), NOW-200));
        assertEquals("B · Casa",LocationSync.place(LocationSync.current(locations,"pc",NOW+3)));
        // A legacy withdrawal without a timestamp cannot prove freshness.
        locations.clear(); versions.put("pc","none"); received.clear();
        assertThrows(IllegalArgumentException.class, () -> LocationSync.apply(locations, versions, received, "pc",
                status("aaaaaaaaaaaaaaaa", place("A", "gps", NOW)), NOW+4));
        assertNull(locations.get("pc"));
    }
}
