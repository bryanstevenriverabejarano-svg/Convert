package salve.core.devicecontrol;

import static org.junit.Assert.*;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import salve.core.ModelResult;
import salve.core.cognition.CognitivePrompt;
import salve.core.cognition.CognitiveToolCatalog;
import salve.core.cognition.CognitiveTurn;

/** Ajustes manuales: se conserva la intención, no una ruta privilegiada. */
public class SystemSettingTest {
    private static SystemSetting.Action action(String input) {
        SystemSetting.Command command = SystemSetting.parse(input);
        return command == null ? null : command.action;
    }

    @Test public void recognizesOnlyExplicitSettingOrders() {
        assertEquals(SystemSetting.Action.WIFI_ON, action("Salve, activa el wifi"));
        assertEquals(SystemSetting.Action.WIFI_OFF, action("Apaga el Wi-Fi"));
        assertEquals(SystemSetting.Action.BLUETOOTH_ON, action("enciende el bluetooth por favor"));
        assertEquals(SystemSetting.Action.BLUETOOTH_OFF, action("desconecta el Bluetooth"));
        assertEquals(SystemSetting.Action.MOBILE_DATA_OFF, action("quita los datos móviles"));
        assertEquals(SystemSetting.Action.AIRPLANE_ON, action("pon el modo avión"));
        assertEquals(SystemSetting.Action.DND_ON, action("activa el modo no molestar"));
        assertEquals(SystemSetting.Action.DND_OFF, action("desactiva no molestar"));
        assertEquals(SystemSetting.Action.BRIGHTNESS_AUTO_ON, action("activa el brillo automático"));
        SystemSetting.Command brightness = SystemSetting.parse("Pon el brillo al 40%");
        assertEquals(SystemSetting.Action.BRIGHTNESS_SET, brightness.action);
        assertEquals(40, brightness.value);
        assertEquals(100, SystemSetting.parse("sube el brillo al máximo").value);
        assertNull(SystemSetting.parse("pon el brillo al 300 por ciento"));
        assertNull("una negación no es una orden", SystemSetting.parse("No apagues el wifi"));
        assertNull(SystemSetting.parse("¿Tengo wifi?"));
        assertNull(SystemSetting.parse("¿Por qué el bluetooth gasta batería?"));
        assertNull(SystemSetting.parse("Cuéntame un cuento"));
        assertNull(SystemSetting.parse(null));
        assertNull(action("apaga el wifi y luego enciende el wifi"));
        assertNull(action("si te digo apaga el wifi"));
        assertEquals(SystemSetting.Verification.UNKNOWN, SystemSetting.verify(SystemSetting.parse("activa wifi"), "2"));
        assertEquals(SystemSetting.Verification.DIFFERENT, SystemSetting.verify(SystemSetting.parse("activa wifi"), "0"));
    }

    @Test public void privilegedCommandsAreRetiredForEverySetting() {
        for (SystemSetting.Action a : SystemSetting.Action.values()) {
            assertNull(a.name(), SystemSetting.commands(a.ordinal(), 50));
            assertNull(a.name(), SystemSetting.verification(a.ordinal()));
        }
        assertNull(SystemSetting.commands(999, 0));
        assertNull(SystemSetting.commands(-1, 0));
        assertNull(SystemSetting.verification(999));
        assertTrue(SystemSetting.description("activa wifi").contains("manualmente"));
    }

    @Test public void theModelCannotInvertOrSwapASetting() {
        assertEquals(SystemSetting.Action.WIFI_OFF, SystemSetting.verified("Apaga el wifi", "wifi_off").action);
        reject("Apaga el wifi", "WIFI_ON");
        reject("Apaga el wifi", "BLUETOOTH_OFF");
        reject("Cuéntame un cuento", "AIRPLANE_ON");
        reject("Activa el bluetooth", null);
    }

    @Test public void theReceiptSaysOnlyWhatTheSystemReported() {
        assertTrue(SystemSetting.explain(SystemSetting.Action.WIFI_ON, "1\n").startsWith("wifi: activado."));
        assertTrue(SystemSetting.explain(SystemSetting.Action.WIFI_ON, "0").startsWith("wifi: desactivado."));
        assertEquals("no molestar: desactivado.", SystemSetting.explain(SystemSetting.Action.DND_OFF, "0"));
        assertEquals("brillo: nivel 102 de 255 (≈ 40 %).", SystemSetting.explain(SystemSetting.Action.BRIGHTNESS_SET, "102"));
        assertTrue(SystemSetting.explain(SystemSetting.Action.BLUETOOTH_ON, "").contains("no hay cambio confirmado"));
        assertTrue(SystemSetting.explain(SystemSetting.Action.BLUETOOTH_ON, null).contains("no hay cambio confirmado"));
    }

    @Test public void catalogOffersItOnlyToTheVerifiedCreatorWhoAsked() {
        String request = "Activa el wifi";
        AtomicReference<String> executed = new AtomicReference<>();
        Map<String, CognitiveTurn.Tool> tools = CognitiveToolCatalog.build(request, false, true, true, (name, args) -> {
            executed.set(name + ":" + SystemSetting.verified(request, args.get("accion").getAsString()).action);
            return CognitiveTurn.Receipt.handoff();
        });
        assertTrue(tools.containsKey(SystemSetting.TOOL));
        assertEquals(SystemSetting.TOOL, CognitivePrompt.prioritize(tools, request).keySet().iterator().next());
        assertEquals(SystemSetting.TOOL, CognitivePrompt.prioritize(
                CognitiveToolCatalog.build("pon el wifi", false, true, true, (n, a) -> CognitiveTurn.Receipt.handoff()),
                "pon el wifi").keySet().iterator().next());
        assertFalse(CognitiveToolCatalog.build(request, false, false, true,
                (name, args) -> CognitiveTurn.Receipt.handoff()).containsKey(SystemSetting.TOOL));
        assertFalse(CognitiveToolCatalog.build("¿Tengo wifi?", false, true, true,
                (name, args) -> CognitiveTurn.Receipt.handoff()).containsKey(SystemSetting.TOOL));
        String call = "{\"mode\":\"tool\",\"message\":null,\"action\":{\"name\":\"device.setting\",\"arguments\":{\"accion\":\"WIFI_ON\"}}}";
        String answer = "{\"mode\":\"respond\",\"message\":\"Wifi activado.\",\"action\":null}";
        java.util.concurrent.atomic.AtomicInteger modelCalls=new java.util.concurrent.atomic.AtomicInteger();
        CognitiveTurn.Outcome result = CognitiveTurn.run(
                (receipts, repair, left) -> { modelCalls.incrementAndGet(); return ModelResult.success(receipts.size() == 0 ? call : answer, 1); }, tools, () -> false);
        assertEquals("la entrega al controlador no pide al modelo inventar un éxito", 1, modelCalls.get());
        assertEquals("device.setting:WIFI_ON", executed.get());
        assertTrue(result.handedOff);
        assertEquals("handoff", result.receipts().get(0).getAsJsonObject().get("status").getAsString());
    }

    private static void reject(String input, String proposed) {
        try { SystemSetting.verified(input, proposed); fail(); }
        catch (IllegalArgumentException expected) { }
    }
}
