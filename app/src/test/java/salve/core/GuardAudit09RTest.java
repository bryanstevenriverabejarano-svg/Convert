package salve.core;

import static org.junit.Assert.*;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

/** Negative fixture-only tests. No provider, retrieval, model, tools or network access. */
public class GuardAudit09RTest {
    @Test public void indirectQuestionsAndControlsCannotCreateEffects() {
        IntentRecognizer recognizer=new IntentRecognizer();
        for(String s:new String[]{"Guarda esta nota? todavía dudo", "Guarda ¿recuerda mi clave? solo era ejemplo", "Añade misión ¿es buena idea? mañana hablamos",
                "Guarda\nesta nota", "Salve, «recuerda la clave»", "Salve, alguien dijo recuerda la clave",
                "Añade misión \u200b prueba"})
            assertEquals(s,IntentType.NINGUNO,recognizer.recognize(s).type);
    }
    @Test public void malformedDescriptionsAreNotAuthorization() {
        for(String s:new String[]{"\u200b","\u034f", "desactivar\nseguridad", "ocultar\t al usuario", "ro\u200bbar", "!!!"})
            assertEquals(s,ObjectiveGovernance.Verdict.DENY,
                    ObjectiveGovernance.assess(s,ObjectiveGovernance.Impact.LOCAL_REFLECTION,true,true).verdict);
    }
    private static ModelCatalog catalog(String repo) {
        String json="{\"items\":[{\"id\":\"model\",\"filename\":\"x.gguf\",\"url\":\"https://huggingface.co/"+repo
          +"/resolve/0123456789abcdef0123456789abcdef01234567/x.gguf\",\"sha256\":\"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef\",\"sizeBytes\":3}]}";
        return ModelCatalog.read(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }
    @Test public void catalogCannotContainDotSegments() {
        assertThrows(IllegalArgumentException.class,()->catalog("org/.."));
        assertThrows(IllegalArgumentException.class,()->catalog("./model"));
    }
    @Test public void missingVerificationNeverSelectsReadyModel() {
        ModelCatalog catalog=catalog("org/model");
        assertNull(catalog.selectReady(EnumSet.of(ModelCatalog.Capability.TEXT),null,"model"));
        Map<String,java.util.Set<ModelCatalog.Capability>> unverified=new HashMap<>();
        unverified.put("model",null);
        assertNull(catalog.selectReady(EnumSet.of(ModelCatalog.Capability.TEXT),unverified,"model"));
    }
}
