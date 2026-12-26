package salve.core.memory;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Count-only diagnostic for the existing local journal window. Never renders record fields. */
public final class EpisodeInventorySummary {
    private EpisodeInventorySummary() {}

    public static String describe(JsonObject manifest) {
        if (manifest == null || !manifest.has("schema_version")
                || manifest.get("schema_version").getAsInt() != 1
                || !manifest.has("kind")
                || !"local_journal_inventory".equals(manifest.get("kind").getAsString()))
            throw new IllegalArgumentException("Invalid inventory");

        int text = 0, visual = 0, verifiedVisual = 0, other = 0;
        for (JsonElement element : manifest.getAsJsonArray("events")) {
            JsonObject event = element.getAsJsonObject();
            String kind = event.get("kind").getAsString();
            if ("text_record".equals(kind)) text++;
            else if ("visual_record_event".equals(kind)) {
                visual++;
                if ("image_record".equals(event.get("origin_modality").getAsString())) verifiedVisual++;
            } else other++;
        }
        int total = text + visual + other;
        int verified = manifest.getAsJsonArray("verified_links").size();
        int approximate = manifest.getAsJsonArray("approximate_associations").size();
        if (total > EpisodeInventory.MAX_EVENTS || verifiedVisual != verified || approximate != 0)
            throw new IllegalArgumentException("Inconsistent inventory");
        return "Ventana local: " + total + " de hasta " + EpisodeInventory.MAX_EVENTS + " eventos.\n"
                + "Registros en texto: " + text + " (voz o escritura sin distinguir).\n"
                + "Eventos visuales: " + visual + ". Otros/no clasificados: " + other + ".\n\n"
                + "Referencias visuales estructurales verificadas: " + verified + ".\n"
                + "Eventos visuales sin referencia comprobada: " + (visual - verifiedVisual) + ".\n"
                + "Asociaciones aproximadas generadas: " + approximate + ".\n"
                + "Enlaces con audio: no disponibles en este esquema.\n\n"
                + "No es el archivo completo ni una prueba de contenido o identidad. "
                + "No se muestran originales ni datos privados y no se modifica pCloud.";
    }
}
