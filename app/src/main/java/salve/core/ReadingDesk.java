package salve.core;

import android.util.Log;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import salve.core.reading.DocumentReading;
import salve.core.reading.StoryShelf;
import salve.core.text.FastText;

/**
 * Su mesa de lectura: lee un documento por partes, lo analiza y hace con él lo que pidió Bryan
 * (guardarlo como cuento, aprender de él, o solo opinar sin guardar nada). Trabaja en su propio
 * hilo de baja prioridad, con el modelo local (lo que lee no sale del móvil), para no bloquear la
 * conversación: entre parte y parte, un mensaje de Bryan se atiende primero.
 */
final class ReadingDesk {
    // Expresiones fijas de limpieza compiladas una sola vez (antes, en cada llamada).
    private static final java.util.regex.Pattern REGEX_1 = java.util.regex.Pattern.compile("\\s*\\n\\s*");
    private static final java.util.regex.Pattern REGEX_2 = java.util.regex.Pattern.compile("[^a-z0-9]+");
    private static final java.util.regex.Pattern REGEX_3 = java.util.regex.Pattern.compile("(^-|-$)");
    private static final java.util.regex.Pattern REGEX_4 = java.util.regex.Pattern.compile("(?i)\\.(pdf|txt|md)$");
    private static final java.util.regex.Pattern REGEX_5 = java.util.regex.Pattern.compile("\\s*\\(\\d+\\)$");
    private static final java.util.regex.Pattern REGEX_6 = java.util.regex.Pattern.compile("[_]+");

    private final MotorConversacional m;
    private final ExecutorService reader = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "salve-lectura");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private volatile StoryShelf shelf;

    ReadingDesk(MotorConversacional m) { this.m = m; }

    StoryShelf shelf() {
        if (shelf == null) synchronized (this) {
            if (shelf == null) shelf = new StoryShelf(new salve.core.mind.MindFileStore(
                    new File(new File(m.context.getNoBackupFilesDir(), "mind"), "stories.json")), System::currentTimeMillis);
        }
        return shelf;
    }

    /** Lo que Bryan le da para leer y para qué (la lectura en voz alta, si la pide, la hace la pantalla). */
    void leer(String name, String text, DocumentReading.Mode mode) {
        leer(name, text, mode, mode == DocumentReading.Mode.STORY, mode != DocumentReading.Mode.LEARN, mode != DocumentReading.Mode.OPINION);
    }

    /**
     * @param illustrate ilustrar lo que se pueda dibujar
     * @param opinion dar su opinión sincera
     * @param save guardarlo (cuento: estantería y recuerdos; si no, recuerdos)
     */
    void leer(String name, String text, DocumentReading.Mode mode, boolean illustrate, boolean opinion, boolean save) {
        if (text == null || text.trim().isEmpty()) { m.hablar("No he encontrado texto en ese documento. Si es escaneado, mándamelo como fotos."); return; }
        String title = cleanTitle(name);
        DocumentReading.Plan plan = DocumentReading.plan(text);
        m.hablar("Voy a leer «" + title + "» con calma" + (plan.chunks.size() > 1 ? ", en " + plan.chunks.size() + " partes" : "")
                + ": " + plannedWork(mode, illustrate, opinion, save) + " Puedes seguir hablando conmigo mientras.");
        try { reader.execute(() -> leerAhora(title, text, plan, mode, illustrate, opinion, save)); }
        catch (java.util.concurrent.RejectedExecutionException closed) { /* la app se cierra */ }
    }

    /**
     * Al cerrar la conversación: deja terminar la lectura en curso pero no acepta más y libera el
     * hilo. Sin esto, cada pantalla recreada dejaba un hilo «salve-lectura» vivo para siempre.
     */
    void close() { reader.shutdown(); }

    /** «lo entenderé, lo ilustraré, te diré qué me parece y lo guardaré en mis cuentos.» */
    static String plannedWork(DocumentReading.Mode mode, boolean illustrate, boolean opinion, boolean save) {
        List<String> parts = new ArrayList<>();
        parts.add(mode == DocumentReading.Mode.STORY ? "lo entenderé" : mode == DocumentReading.Mode.LEARN ? "sacaré lo importante" : "lo analizaré");
        if (illustrate) parts.add("lo ilustraré");
        if (opinion) parts.add("te diré qué me parece");
        parts.add(save ? (mode == DocumentReading.Mode.STORY ? "lo guardaré en mis cuentos" : "lo guardaré en mis recuerdos") : "no lo guardaré");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) b.append(i == 0 ? "" : i == parts.size() - 1 ? " y " : ", ").append(parts.get(i));
        return b.append('.').toString();
    }

    private void leerAhora(String title, String text, DocumentReading.Plan plan, DocumentReading.Mode mode,
                           boolean illustrate, boolean opinion, boolean save) {
        try {
            if (m.llm == null) { m.hablar("Ahora no tengo un modelo cargado para leer. Prueba en un momento."); return; }
            List<String> notes = new ArrayList<>();
            for (int i = 0; i < plan.chunks.size(); i++) {
                if (m.closed) return;
                m.estado("Leyendo «" + title + "»: parte " + (i + 1) + " de " + plan.chunks.size() + "…");
                ModelResult r = m.llm.generateResult(DocumentReading.notesPrompt(mode, title, i + 1, plan.chunks.size(), plan.chunks.get(i)),
                        SalveLLM.Role.CONVERSACIONAL);
                if (r.isSuccess() && r.getText() != null && !r.getText().trim().isEmpty()) {
                    String n = REGEX_1.matcher(r.getText().trim()).replaceAll(" · ");
                    notes.add(n.length() > DocumentReading.NOTE_CHARS ? n.substring(0, DocumentReading.NOTE_CHARS - 1) + "…" : n);
                } else notes.add("(no pude tomar notas de esta parte)");
            }
            m.estado("Pensando en lo que he leído…");
            ModelResult fin = m.llm.generateResult(DocumentReading.finalPrompt(mode, title, notes, plan.sampled(), opinion), SalveLLM.Role.CONVERSACIONAL);
            if (!fin.isSuccess()) { m.hablar("He leído «" + title + "», pero no he conseguido terminar de analizarlo. Pídemelo otra vez en un rato."); return; }
            DocumentReading.Analysis a = DocumentReading.parse(mode, fin.getText(), title);
            String date = salve.core.mind.Biography.date(System.currentTimeMillis());
            boolean saved = false;
            if (save && mode == DocumentReading.Mode.STORY) {
                String file = guardarTexto(a.title, text);
                shelf().add(a, file);
                List<String> tags = new ArrayList<>(java.util.Arrays.asList("cuento", "lectura"));
                for (String c : a.characterNames()) if (tags.size() < 8) tags.add(c);
                m.memoria.guardarRecuerdo(a.memoryText(date), "alegria", 6, tags);
                saved = true;
            } else if (save) {
                m.memoria.guardarRecuerdo(a.memoryText(date), "curiosidad", 6, java.util.Arrays.asList("lectura", "documento",
                        mode == DocumentReading.Mode.LEARN ? "aprendizaje" : "opinion"));
                saved = true;
            }
            if (saved) m.mind().indexNewMemoriesAsync();
            // Lo que aprendió de un documento se ancla a sus esquemas cuando sueñe.
            if (saved && mode == DocumentReading.Mode.LEARN) m.mind().concepts().queue(a.title);
            m.registrarAccion(salve.core.mind.SelfActionLog.Kind.READ, "«" + a.title + "»",
                    "lo leí y " + plannedWork(mode, illustrate, opinion, saved).replace("lo entenderé", "lo entendí")
                            .replace("sacaré", "saqué").replace("lo analizaré", "lo analicé").replace("lo ilustraré", "lo ilustré")
                            .replace("te diré", "te dije").replace("lo guardaré", "lo guardé").replace("no lo guardaré", "no lo guardé"));
            String told = a.spoken(saved, plan.sampled(), opinion, illustrate);
            // Ilustrado: cada escena o cosa que reconoce en su repertorio lleva su dibujo.
            if (illustrate) {
                salve.sketch.SketchLibrary library = salve.sketch.Sketches.library(m.context);
                if (library != null) told = salve.sketch.StoryIllustrator.annotate(told, library, false);
            }
            // Si me lo está leyendo en voz alta, espero a que termine: hablar ahora lo cortaría.
            for (int waited = 0; waited < 1800 && m.leyendoEnVozAlta(); waited++) Thread.sleep(1000);
            m.hablar(told);
        } catch (Exception failure) {
            Log.w(MotorConversacional.TAG, "Lectura interrumpida: " + failure.getClass().getSimpleName());
            m.hablar("Me he quedado a medias leyendo «" + title + "». Vuelve a dármelo y lo intento otra vez.");
        }
    }

    /** Clarify genuinely ambiguous explicit titles without running an unrelated memory inference.
     * Only the authorized current catalog is evidence here; no authorship or content is assumed. */
    String ambiguousStoryNotice(String input,String resolved,java.util.function.BooleanSupplier current){
        if(current==null||!current.getAsBoolean()||!salve.core.reading.StorySourceEvidence.requested(input)
                ||salve.core.reading.ArchivedStoryNotice.compare(input))return "";
        try{
            java.util.List<StoryShelf.Story> stories=shelf().all();
            java.util.List<String> titles=new java.util.ArrayList<>();
            for(StoryShelf.Story story:stories)titles.add(story.title);
            java.util.List<Integer> selected=salve.core.reading.StorySourceEvidence.selectCandidates(input,resolved,titles);
            if(selected.size()<2||!current.getAsBoolean())return "";
            java.util.List<String> names=new java.util.ArrayList<>();
            for(int i:selected)names.add(titles.get(i));
            java.util.List<String> latest=new java.util.ArrayList<>();
            for(StoryShelf.Story story:shelf().all())latest.add(story.title);
            if(!titles.equals(latest)||!current.getAsBoolean())return "";
            return salve.core.reading.ArchivedStoryNotice.clarify(names);
        }catch(Exception unavailable){return "";}
    }

    /** Retrieve named archived works as separate quoted data, not merged recollections. */
    String storySourceContext(String input,String resolved,java.util.function.BooleanSupplier current){
        if(current==null||!current.getAsBoolean()||!salve.core.reading.StorySourceEvidence.requested(input))return "";
        try{
            java.util.List<StoryShelf.Story> stories=shelf().all();java.util.List<String> titles=new java.util.ArrayList<>();
            for(StoryShelf.Story s:stories)titles.add(s.title);
            java.util.List<Integer> selected=salve.core.reading.StorySourceEvidence.selectCandidates(input,resolved,titles);
            final boolean debug=(m.context.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0;
            if(debug && current.getAsBoolean()) Log.i("SalveRecallRoute", "selection count="+selected.size());
            if(selected.isEmpty()||!current.getAsBoolean())return "";
            java.util.ArrayList<String> contexts=new java.util.ArrayList<>();
            for(int index:selected){
                String fragment=readStoryContext(stories.get(index),input,resolved,current,selected.size()==1?1400:500);
                if(!fragment.isEmpty())contexts.add(fragment);
            }
            if(debug && current.getAsBoolean()) Log.i("SalveRecallRoute", "read count="+contexts.size());
            if(contexts.isEmpty()||!current.getAsBoolean())return "";
            if(selected.size()==1)return contexts.get(0);
            String result="VARIAS OBRAS ARCHIVADAS COMPARTEN EL NOMBRE PEDIDO ("+selected.size()+
                    " coincidencias, "+contexts.size()+" textos disponibles). Distingue los títulos y sus pasajes; " +
                    "no mezcles relatos, no atribuyas autor sin evidencia y no sustituyas por otro recuerdo. " +
                    "Si las dos obras tratan el mismo tema, explica lo que coincide y diferencia lo que no; " +
                    "si no puedes determinar cuál quiere, pregunta sin inventar.\n"+String.join("\n",contexts);
            return result.length()<=3000&&current.getAsBoolean()?result:"";
        }catch(Exception unavailable){return "";}
    }

    private String readStoryContext(StoryShelf.Story story,String input,String resolved,
                                    java.util.function.BooleanSupplier current,int maxExcerpt){
        try {
            String title=story.title,filename=story.file;long at=story.at;boolean told=story.told;
            if(filename==null||filename.contains("/")||filename.contains("\\")||filename.contains(".."))return "";
            File dir=new File(m.context.getFilesDir(),"library").getCanonicalFile(),file=new File(dir,filename).getCanonicalFile();
            if(!dir.equals(file.getParentFile())||!filename.equals(file.getName())||!file.isFile()||file.length()>4_000_000L)return "";
            long byteLength=file.length(),modified=file.lastModified();String text=new String(java.nio.file.Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);
            if(!current.getAsBoolean()||file.length()!=byteLength||file.lastModified()!=modified||story.at!=at||!java.util.Objects.equals(story.file,filename)||!java.util.Objects.equals(story.title,title))return "";
            boolean stillCatalogued=false;for(StoryShelf.Story live:shelf().all())if(live.at==at&&live.told==told&&java.util.Objects.equals(live.title,title)&&java.util.Objects.equals(live.file,filename)){stillCatalogued=true;break;}
            if(!stillCatalogued||!current.getAsBoolean())return "";
            String result=salve.core.reading.StorySourceEvidence.context(title,at,told,text,input+" "+(resolved==null?"":resolved),maxExcerpt);
            // No new memory, tool command, or library write occurs in this lookup.
            return current.getAsBoolean()?result:"";
        }catch(Exception unavailable){return "";}
    }

    /** «¿Qué cuentos tienes?» y «léeme el cuento de …». @return respuesta, o null si no es eso */
    String comandoCuentos(String entrada) {
        if (DocumentReading.asksForStoryList(entrada)) return abrirRepertorio();
        String wanted = DocumentReading.storyToRetell(entrada);
        if (wanted == null) return null;
        StoryShelf.Story s = shelf().find(wanted);
        if (s == null) return null; // no es uno de los suyos: que siga la conversación (puede inventarlo)
        String text = leerTexto(s.file);
        if (text == null) return "Recuerdo «" + s.title + "»: " + s.summary + " Pero ya no tengo el texto entero para leértelo.";
        String shown = text.length() > 8000 ? text.substring(0, 8000).trim() + "…\n\n(Es largo: te he leído el principio.)" : text.trim();
        salve.sketch.SketchLibrary library = salve.sketch.Sketches.library(m.context);
        return "«" + s.title + "»\n\n" + (library == null ? shown : salve.sketch.StoryIllustrator.annotate(shown, library, false));
    }

    /**
     * «Guarda ese cuento en tu repertorio»: el último cuento que contó en el chat va a su
     * estantería de verdad (con su texto entero, y sin borrar la versión anterior si ya lo tenía).
     * @return respuesta, o null si no es eso
     */
    String guardarCuentoContado(String entrada, java.util.List<salve.core.conversation.ChatMessage> historial) {
        String pedido = salve.core.reading.ToldStory.saveRequest(entrada);
        if (pedido == null) return null;
        String[] ultimo = salve.core.reading.ToldStory.last(historial);
        if (ultimo == null) return "No encuentro ningún cuento que te haya contado en esta conversación. Pídeme uno y luego dime «guarda ese cuento».";
        // Los cuentos que cuento ya se guardan solos: si es ese, solo cambia el nombre si me das uno.
        StoryShelf.Story ya = guardadoIgual(ultimo[0]);
        if (ya != null) {
            if (!pedido.isEmpty() && !salve.core.reading.DocumentReading.normalize(pedido).equals(salve.core.reading.DocumentReading.normalize(ya.title))) {
                String antes = ya.title;
                shelf().rename(ya, pedido);
                return "Ya lo tenía guardado como «" + antes + "»; ahora se llama «" + pedido + "». Está en mi repertorio de cuentos.";
            }
            return "Ya lo tenía guardado en mi repertorio como «" + ya.title + "». Dime «repertorio de cuentos» y lo ves con los demás.";
        }
        String title = !pedido.isEmpty() ? pedido : !ultimo[1].isEmpty() ? ultimo[1] : salve.core.reading.ToldStory.fallbackTitle(ultimo[0]);
        StoryShelf.Story s = guardarContado(title, ultimo[0], true);
        if (s == null) return "No he podido guardar «" + title + "»: falló al escribirlo en el móvil. No está guardado.";
        return "Guardado de verdad: «" + title + "» ya está en mi repertorio de cuentos"
                + (s.versions() > 1 ? " (es la versión " + s.versions() + "; la anterior también la conservo)" : "")
                + ". Dime «repertorio de cuentos» para verlos todos y elegir uno.";
    }

    /**
     * Cada cuento que inventa o cuenta en el chat se guarda solo en su repertorio (Bryan lo pidió:
     * «que vaya guardando»). Si vuelve a contar uno con el mismo título, es una versión nueva.
     */
    void guardarSiEsCuento(String entrada, String respuesta, java.util.List<salve.core.conversation.ChatMessage> historial) {
        if (!m.creatorSide() || !salve.core.reading.ToldStory.isStoryRequest(entrada, historial)) return;
        String text = salve.core.reading.ToldStory.clean(respuesta);
        if (text.length() < salve.core.reading.ToldStory.MIN_CHARS || guardadoIgual(text) != null) return;
        String title = salve.core.reading.ToldStory.titleFromRequest(entrada);
        if (title.isEmpty()) title = salve.core.reading.ToldStory.titleFromHistory(historial);
        if (title.isEmpty()) title = salve.core.reading.ToldStory.fallbackTitle(text);
        guardarContado(title, text, false);
    }

    private StoryShelf.Story guardarContado(String title, String text, boolean requested) {
        String file = guardarTexto(title, text);
        if (file == null) return null;
        StoryShelf.Story s = shelf().addTold(title, salve.core.reading.ToldStory.summary(text), file);
        m.memoria.guardarRecuerdo((requested ? "Por petición explícita de Bryan guardé" : "El archivo automático guardó") + " en mi repertorio el cuento «" + title + "» que le conté a Bryan" + (s.versions() > 1
                        ? " (es la versión " + s.versions() + "; las anteriores también las guardo)" : "") + ": " + s.summary,
                "neutro", 7, java.util.Arrays.asList("cuento", "mi_cuento", "ficcion", requested ? "guardado_solicitado" : "archivo_automatico"));
        m.mind().indexNewMemoriesAsync();
        m.registrarAccion(salve.core.mind.SelfActionLog.Kind.READ, "«" + title + "»", "guardé en mi repertorio un cuento que conté");
        return s;
    }

    /** El cuento guardado con este mismo texto (para no guardarlo dos veces); null si no hay. */
    private StoryShelf.Story guardadoIgual(String text) {
        java.util.List<StoryShelf.Story> all = shelf().all();
        for (int i = all.size() - 1, n = 0; i >= 0 && n < 20; i--) {
            StoryShelf.Story s = all.get(i);
            if (!s.told) continue;
            n++;
            String saved = leerTexto(s.file);
            if (saved != null && saved.trim().equals(text.trim())) return s;
        }
        return null;
    }

    /** «Repertorio de cuentos»: abre el panel para elegir uno. */
    String abrirRepertorio() {
        try {
            m.context.startActivity(new android.content.Intent(m.context, salve.presentation.ui.StoryRepertoireActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException unavailable) { return shelf().describe(); }
        java.util.List<StoryShelf.Story> all = shelf().all();
        if (all.isEmpty()) return "Te abro mi repertorio de cuentos, pero aún está vacío. Los cuentos que te cuente se irán guardando solos.";
        int told = 0;
        for (StoryShelf.Story s : all) if (s.told) told++;
        return "Te abro mi repertorio de cuentos: " + told + (told == 1 ? " inventado por mí" : " inventados por mí") + " y "
                + (all.size() - told) + (all.size() - told == 1 ? " leído" : " leídos") + ". Toca el que quieras y te lo cuento.";
    }

    private String guardarTexto(String title, String text) {
        try {
            File dir = new File(m.context.getFilesDir(), "library");
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            String slug = REGEX_3.matcher(REGEX_2.matcher(FastText.stripMarks(java.text.Normalizer.normalize(title.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD))).replaceAll("-")).replaceAll("");
            if (slug.length() > 40) slug = slug.substring(0, 40);
            File f = new File(dir, (slug.isEmpty() ? "cuento" : slug) + "-" + System.currentTimeMillis() + ".txt");
            java.nio.file.Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
            return f.getName();
        } catch (Exception failure) { return null; }
    }

    private String leerTexto(String file) {
        if (file == null || file.contains("/") || file.contains("..")) return null;
        try {
            File f = new File(new File(m.context.getFilesDir(), "library"), file);
            if (!f.isFile() || f.length() > 4_000_000) return null;
            return new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (Exception unreadable) { return null; }
    }

    /** «El_dragon-final.pdf» → «El dragon final». */
    static String cleanTitle(String name) {
        String t = name == null ? "" : FastText.collapseSpaces(REGEX_6.matcher(REGEX_5.matcher(REGEX_4.matcher(name).replaceAll("")).replaceAll("")).replaceAll(" ")).trim();
        return t.isEmpty() ? "el documento" : t;
    }
}


