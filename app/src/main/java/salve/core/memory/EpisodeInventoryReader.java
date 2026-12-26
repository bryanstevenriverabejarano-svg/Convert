package salve.core.memory;

import android.content.Context;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import salve.data.db.MemoriaDatabase;
import salve.data.db.SyncEventEntity;

/** On-demand diagnostic reader. Call from a background worker; does not write or sync anything. */
public final class EpisodeInventoryReader {
    private EpisodeInventoryReader() {}

    public static JsonObject latest(Context context) {
        List<EpisodeInventory.Entry> input = new ArrayList<>();
        for (SyncEventEntity event : MemoriaDatabase.getInstance(context).syncEventDao()
                .getLast(EpisodeInventory.MAX_EVENTS)) {
            input.add(new EpisodeInventory.Entry(event.id, event.createdAt, event.payload));
        }
        return EpisodeInventory.project(input);
    }
}
