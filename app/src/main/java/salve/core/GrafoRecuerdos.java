package salve.core;

import android.content.Context;
import android.util.Log;

import salve.data.db.MemoriaDatabase;
import salve.data.db.RecuerdoEntity;
import salve.core.memory.MemoryProvenance;
import salve.data.sync.CloudSyncManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Regenerable view of the current Room memories, with no raw historical outbox text. */
public final class GrafoRecuerdos {

    private static final String TAG = "GrafoRecuerdos";

    private GrafoRecuerdos() {}

    /** Genera graph.json + memories_index.json; la subida requiere sincronización habilitada. */
    public static void generar(Context ctx) {
        schedule(ctx);
    }

    /** Visual persistence uses the same deterministic projection. */
    public static void generarVisual(Context ctx) { schedule(ctx); }

    /**
     * Un único trabajador de baja prioridad para el grafo. Antes cada mensaje abría un hilo nuevo
     * que releía 200 eventos, reescribía y subía tres archivos y además pedía un resumen al modelo
     * local, que comparte el candado de inferencia con la respuesta a Bryan.
     */
    private static final java.util.concurrent.ExecutorService WORKER =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "salve-grafo");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
    /** Peticiones que llegan mientras otra espera en cola se funden en esa misma generación. */
    private static final java.util.concurrent.atomic.AtomicBoolean QUEUED = new java.util.concurrent.atomic.AtomicBoolean();
    private static final Object GRAPH_LOCK = new Object();

    /** Drop derived files after a committed deletion; rebuild from the currently live rows. */
    public static void invalidateAfterDeletion(Context ctx) {
        synchronized (GRAPH_LOCK) {
            File base = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS);
            if (base != null) {
                File dir = new File(base, "recuerdos");
                for (String name : new String[]{"graph.json", "memories_index.json"}) {
                    File artifact = new File(dir, name);
                    new android.util.AtomicFile(artifact).delete();
                }
            }
        }
        generarVisual(ctx);
    }

    private static void schedule(Context ctx) {
        if (!QUEUED.compareAndSet(false, true)) return; // ya hay una generación pendiente que lo incluirá
        Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        try {
            WORKER.execute(() -> {
                QUEUED.set(false);
                generarAhora(app);
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) {
            QUEUED.set(false);
        }
    }

    private static void generarAhora(Context ctx) {
        synchronized (GRAPH_LOCK) {
            try {
                // Use canonical still-live rows, including after a profile tombstone.
                MemoriaDatabase db = MemoriaDatabase.getInstance(ctx);
                List<MemoryGraphProjection.Source> live = new java.util.ArrayList<>();
                List<RecuerdoEntity> rows = db.recuerdoDao().recientes(200);
                for (RecuerdoEntity row : rows) {
                    live.add(new MemoryGraphProjection.Source(row.id, row.timestamp, MemoryProvenance.kind(row)));
                }
                List<MemoryGraphProjection.Source> eventos = MemoryGraphProjection.newest(live, 200);

                // 2) Construimos nodos / enlaces simples (secuencia temporal)
                JSONArray nodes = new JSONArray();
                JSONArray links = new JSONArray();
                JSONArray index = new JSONArray();

                String prevId = null;
                for (MemoryGraphProjection.Source e : eventos) {
                    String id = "recuerdos:" + e.id;
                    String type = e.kind;
                    // The view/export is not a second store of private memory text.
                    String title = type + " · " + id;

                    JSONObject n = new JSONObject();
                    n.put("id", id);
                    n.put("title", title);
                    n.put("group", type);
                    nodes.put(n);

                    // pequeño índice de recuerdos (lista)
                    JSONObject item = new JSONObject();
                    item.put("id", id);
                    item.put("type", type);
                    item.put("time_ms", e.time);
                    item.put("title", title);
                    index.put(item);

                    if (prevId != null) {
                        JSONObject l = new JSONObject();
                        l.put("source", prevId);
                        l.put("target", id);
                        links.put(l);
                    }
                    prevId = id;
                }

                appendVisualGraph(db, nodes, links);
                JSONObject graph = new JSONObject();
                graph.put("nodes", nodes);
                graph.put("links", links);
                graph.put("derived", true);
                // Current projection metadata only, not a model-generated factual claim.
                graph.put("recent_sources", recentSources(eventos));
                graph.put("topic_suggestions", topicSuggestions(rows));

                // 3) Guardamos archivos a disco app (Documents/recuerdos/)
                File parent = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS);
                if (parent == null) throw new java.io.IOException("No storage");
                File base = new File(parent, "recuerdos");
                if (!base.exists()) base.mkdirs();

                File graphFile = new File(base, "graph.json");
                writeAtomic(graphFile, graph.toString());

                File indexFile = new File(base, "memories_index.json");
                writeAtomic(indexFile, index.toString());

                // 4) (Opcional) copias viewer.html desde assets si quieres subirlo también
                File viewerFile = new File(base, "viewer.html");
                if (!viewerFile.exists()) {
                    // si colocaste viewer.html en /app/src/main/assets/
                    try (java.io.InputStream in = ctx.getAssets().open("viewer.html");
                         FileOutputStream out = new FileOutputStream(viewerFile)) {
                        byte[] buf = new byte[8192];
                        int r;
                        while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
                    } catch (Exception ignored) {}
                }

                // Do not persist an LLM narrative copied from private content in the journal.
                // The recent-source view already carries dates, source IDs and provenance.
                Log.d(TAG, "Grafo generado localmente");
                CloudSyncManager.GraphUploadState queued = CloudSyncManager.uploadGrafoBundle(ctx, graphFile, indexFile, viewerFile);
                Log.d(TAG, "Sincronización del grafo: " + queued.name());

            } catch (Exception e) {
                Log.e(TAG, "Generación del grafo no confirmada: " + e.getClass().getSimpleName());
            }
        }
    }

    /** Export the actual identity edges, including corrections, instead of inferring them from event text. */
    private static void appendVisualGraph(MemoriaDatabase db, JSONArray nodes, JSONArray links) throws Exception {
        java.util.Set<Long> addedPeople = new java.util.HashSet<>();
        for (salve.data.db.KnowledgeNodeEntity photo : db.knowledgeNodeDao().fetchPorTipo("foto", 200)) {
            JSONObject node = new JSONObject();
            node.put("id", "knowledge:" + photo.id); node.put("title", "Foto · " + photo.id);
            node.put("group", "foto"); nodes.put(node);
            for (salve.data.db.KnowledgeRelationEntity edge : db.knowledgeRelationDao().relacionesDeNodo(photo.id, 20)) {
                if (!salve.core.visual.VisualMemoryRepository.EDGE.equals(edge.tipoRelacion) || edge.destinoId != photo.id) continue;
                salve.data.db.KnowledgeNodeEntity person = db.knowledgeNodeDao().findById(edge.origenId);
                if (person == null) continue;
                if (addedPeople.add(person.id)) {
                    JSONObject p = new JSONObject(); p.put("id", "knowledge:" + person.id);
                    p.put("title", "Persona · " + person.id); p.put("group", "persona_confirmada");
                    nodes.put(p);
                }
                JSONObject link = new JSONObject(); link.put("source", "knowledge:" + person.id);
                link.put("target", "knowledge:" + photo.id); link.put("type", edge.tipoRelacion);
                links.put(link);
            }
        }
    }

    private static JSONArray topicSuggestions(List<RecuerdoEntity> sourceRows) throws Exception {
        List<RecuerdoEntity> rows = new java.util.ArrayList<>();
        List<String> texts = new java.util.ArrayList<>();
        for (RecuerdoEntity row : sourceRows) {
            if (row.id <= 0 || !MemoryProvenance.isPersonalCandidate(row)) continue;
            rows.add(row); texts.add(row.frase);
        }
        JSONArray result = new JSONArray();
        java.util.Map<Integer, List<Integer>> clusters = new MemoriaSemantica().agruparEnClusters(texts);
        for (List<Integer> members : clusters.values()) {
            JSONObject group = new JSONObject();
            JSONArray evidence = new JSONArray();
            for (int index : members) {
                RecuerdoEntity row = rows.get(index);
                JSONObject source = new JSONObject();
                source.put("source", "recuerdos:" + row.id);
                source.put("time_ms", row.timestamp);
                source.put("provenance", MemoryProvenance.kind(row));
                evidence.put(source);
            }
            group.put("type", "approximate_topic_not_fact");
            group.put("sources", evidence);
            result.put(group);
        }
        return result;
    }

    private static JSONArray recentSources(List<MemoryGraphProjection.Source> sources) throws Exception {
        JSONArray result = new JSONArray();
        for (MemoryGraphProjection.Source source : MemoryGraphProjection.newest(sources, 40)) {
            JSONObject item = new JSONObject();
            item.put("source", "recuerdos:" + source.id);
            item.put("time_ms", source.time);
            item.put("provenance", source.kind);
            result.put(item);
        }
        return result;
    }

    private static void writeAtomic(File target, String text) throws java.io.IOException {
        android.util.AtomicFile file = new android.util.AtomicFile(target);
        FileOutputStream stream = file.startWrite();
        try {
            stream.write(text.getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
        } catch (java.io.IOException | RuntimeException failure) {
            file.failWrite(stream);
            throw failure;
        }
    }
}
