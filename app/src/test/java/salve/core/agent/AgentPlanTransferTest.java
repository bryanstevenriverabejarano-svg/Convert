package salve.core.agent;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class AgentPlanTransferTest {
    private static AgentRun interrupted() {
        AgentRun run = new AgentRun();
        run.id = "id-no-exportar";
        run.owner = "dueño-no-exportar";
        run.goal = "Contrasta dos lecturas del club de astronomía 🌙";
        run.status = "RUNNING";
        run.outline.addAll(Arrays.asList("Leer las fichas", "Contrastar y citar"));
        run.codeAllowed = true;
        run.bridge = "puente-privado-no-exportar";
        run.pending = new AgentRun.Pending("id-pendiente", "code.python", "pendiente-no-exportar");
        run.observations.add(new AgentRun.Observation("recibo-local", "memory.lookup", "SUCCESS", "recuerdo-no-exportar"));
        run.observations.add(new AgentRun.Observation("recibo-error", "web.read", "ERROR", "fallo-no-exportar"));
        run.answer = "borrador-no-exportar";
        return run;
    }
    private static AgentPlanTransfer read(byte[] bytes) throws IOException {
        return AgentPlanTransfer.read(new ByteArrayInputStream(bytes));
    }

    @Test public void twoDeviceRoundTripKeepsProgressForReviewWithoutCopyingAuthority() throws Exception {
        AgentRun source = interrupted();
        byte[] bytes = AgentPlanTransfer.encode(source);
        String json = new String(bytes, StandardCharsets.UTF_8);
        assertFalse(json.contains("no-exportar"));
        for (String field : Arrays.asList("\"bridge\"", "\"pending\"", "\"answer\"", "\"codeAllowed\"", "\"observations\""))
            assertFalse(json.contains(field));
        AgentPlanTransfer incoming = read(bytes);
        assertEquals(source.goal, incoming.goal);
        assertEquals("RUNNING", incoming.status);
        assertEquals(source.outline, incoming.outline);
        assertEquals(2, incoming.savedSteps);
        assertEquals(1, incoming.usefulSteps);
        assertEquals("RUNNING", source.status);
        assertEquals("id-pendiente", source.pending.id);
    }

    @Test public void importedExecutionsUnknownFieldsAndInvalidTypesAreRejected() {
        byte[] packet = AgentPlanTransfer.encode(interrupted());
        String json = new String(packet, StandardCharsets.UTF_8);
        for (String invalid : Arrays.asList(json.substring(0, json.length() - 1) + ",\"codeAllowed\":true}",
                json.replace("\"usefulSteps\":1", "\"usefulSteps\":9"),
                json.replace("\"savedSteps\":2", "\"savedSteps\":\"2\""),
                json.replace("salve-plan-preview-1", "salve-plan-preview-2"),
                json + "{}", "[]", "{\"format\":\"salve-plan-preview-1\"}")) {
            assertNotEquals(json, invalid);
            assertThrows(IOException.class, () -> read(invalid.getBytes(StandardCharsets.UTF_8)));
        }
        assertThrows(IOException.class, () -> read(interrupted().encode().getBytes(StandardCharsets.UTF_8)));
    }

    @Test public void capsInputAndRejectsBrokenUtf8() {
        assertThrows(IOException.class, () -> read(new byte[AgentPlanTransfer.MAX_BYTES + 1]));
        assertThrows(IOException.class, () -> read(new byte[]{(byte) 0xc3, (byte) 0x28}));
    }
}
