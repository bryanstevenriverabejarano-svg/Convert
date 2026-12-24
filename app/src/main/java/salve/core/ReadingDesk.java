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
    private final ExecutorService reader = new java.util.concurrent.ThreadPoolExecutor(1,1,0L,
            java.util.concurrent.TimeUnit.MILLISECONDS, new java.util.concurrent.ArrayBlockingQueue<>(2), r -> {
        Thread t = new Thread(r, "salve-lectura"); t.setPriority(Thread.MIN_PRIORITY); return t;
    });
    private volatile StoryShelf shelf;
    private volatile boolean closed;
    private salve.core.reading.ToldStory.Generated lastGenerated;
    private StoryShelf.Story generatedSaved;

    private boolean current(long generation) {
        return !closed && !Thread.currentThread().isInterrupted() && m.privateSessionCurrent(generation);
    }
    private void speak(long generation,String text) {
        if(current(generation))m.withPrivateSession(generation,()->m.deliverResponse(text,salve.avatar.AvatarMotionProtocol.parse(""),false,true,true));
    }
    private void state(long generation,String text) { if(current(generation))m.estado(text); }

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
        final long generation=m.privateSessionGeneration();
        if(generation<0 || closed){m.deliverResponse("Necesito verificar al propietario antes de leer o guardar documentos.",salve.avatar.AvatarMotionProtocol.parse(""),false,true,false);return;}
        if (text == null || text.trim().isEmpty()) { speak(generation,"No he encontrado texto en ese documento. Si es escaneado, mándamelo como fotos.");return; }
        if(text.length()>DocumentReading.MAX_DOCUMENT_BYTES || text.getBytes(StandardCharsets.UTF_8).length>DocumentReading.MAX_DOCUMENT_BYTES) {
            speak(generation,"El documento supera el límite local de lectura de 4 MB. Divide el documento para analizarlo sin perder partes.");return;
        }
        final String title=cleanTitle(name);
        final boolean persist=save && mode!=DocumentReading.Mode.OPINION;
        try {
            reader.execute(()->{
                if(!current(generation))return;
                DocumentReading.Plan plan=DocumentReading.plan(text);
                speak(generation,"Voy a leer «"+title+"» con calma"+(plan.chunks.size()>1?", en "+plan.chunks.size()+" partes":"")
                        +": "+plannedWork(mode,illustrate,opinion,persist)+" Puedes seguir hablando conmigo mientras.");
                leerAhora(title,text,plan,mode,illustrate,opinion,persist,generation);
            });
        } catch(java.util.concurrent.RejectedExecutionException busy) {
            speak(generation,"La cola de lectura está ocupada. Inténtalo cuando termine una lectura.");
        }
    }

    /** Revoke pending and in-flight work; no callback may publish after a close. */
    void close() { closed=true; reader.shutdownNow(); }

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

    private void leerAhora(String title,String text,DocumentReading.Plan plan,DocumentReading.Mode mode,
                           boolean illustrate,boolean opinion,boolean save,long generation) {
        try {
            if(!current(generation))return;
            if(m.llm==null){speak(generation,"Ahora no tengo un modelo cargado para leer.");return;}
            List<String> notes=new ArrayList<>();
            List<Integer> completed=new ArrayList<>();
            for(int i=0;i<plan.chunks.size();i++){
                if(!current(generation))return;
                int position=plan.positions.get(i);
                state(generation,"Leyendo «"+title+"»: parte "+position+" de "+plan.total+"…");
                ModelResult r=m.llm.generateLocalResult(DocumentReading.notesPrompt(mode,title,position,plan.total,plan.chunks.get(i)),
                        SalveLLM.Role.CONVERSACIONAL,null);
                if(!current(generation))return;
                if(r.isSuccess() && r.getText()!=null && !r.getText().trim().isEmpty()){
                    String n=REGEX_1.matcher(r.getText().trim()).replaceAll(" · ");
                    notes.add("Parte original "+position+": "+(n.length()>DocumentReading.NOTE_CHARS?n.substring(0,DocumentReading.NOTE_CHARS-1)+"…":n));
                    completed.add(position);
                }else notes.add("Parte original "+position+": sin notas; no analizada");
            }
            if(completed.isEmpty()){speak(generation,"No pude analizar ninguna parte de «"+title+"». No se ha guardado como conocimiento.");return;}
            state(generation,"Pensando en las partes analizadas…");
            ModelResult fin=m.llm.generateLocalResult(DocumentReading.finalPrompt(mode,title,notes,plan.sampled()||completed.size()!=plan.total,opinion),
                    SalveLLM.Role.CONVERSACIONAL,null);
            if(!current(generation))return;
            if(!fin.isSuccess()){speak(generation,"No pude terminar el análisis de «"+title+"». No se ha guardado como conocimiento.");return;}
            DocumentReading.Analysis a=DocumentReading.parse(mode,fin.getText(),title);
            a.attachCoverage(plan,completed);
            if(!a.usable()){speak(generation,a.spoken(false,plan.sampled(),opinion,false));return;}
            String date=salve.core.mind.Biography.date(System.currentTimeMillis());
            boolean shelfSaved=false,memorySaved=false;
            if(save && a.isStructured() && mode==DocumentReading.Mode.STORY && current(generation)){
                String file=guardarTexto(text,generation);
                if(file!=null && current(generation)){
                    StoryShelf.Story story=shelf().add(a,file,()->current(generation));
                    shelfSaved=story!=null;
                    if(!shelfSaved && shelf().available() && current(generation))
                        new File(new File(m.context.getFilesDir(),"library"),file).delete();
                }
            }
            if(save && a.canArchiveKnowledge() && (mode!=DocumentReading.Mode.STORY || shelfSaved) && current(generation)){
                List<String> tags=new ArrayList<>(java.util.Arrays.asList("lectura","fuente_documental","analisis_no_verificado"));
                if(mode==DocumentReading.Mode.STORY){tags.add("cuento");for(String name:a.characterNames())if(tags.size()<8)tags.add(name);}
                m.memoria.guardarRecuerdo(a.memoryText(date), "curiosidad",6,tags);
                memorySaved=m.memoria.confirmarPersistenciaPendiente();
            }
            if(!current(generation))return;
            if(memorySaved)m.mind().indexNewMemoriesAsync();
            // The analysis is a source-attributed interpretation, not a verified new fact or learned skill.
            if(save || mode!=DocumentReading.Mode.OPINION)
                m.registrarAccion(salve.core.mind.SelfActionLog.Kind.READ,"lectura documental",
                    "Analicé "+completed.size()+" de "+plan.total+" partes; repertorio="+shelfSaved+
                    "; memoria local confirmada="+memorySaved);
            String told=a.spoken(mode==DocumentReading.Mode.STORY ? shelfSaved && memorySaved:memorySaved,
                    plan.sampled(),opinion,illustrate);
            if(save && mode==DocumentReading.Mode.STORY && shelfSaved && !memorySaved)
                told+="\n\nEl texto original sí está archivado en el repertorio con su cobertura de análisis; no confirmo guardado en recuerdos.";
            else if(save && !memorySaved) told+="\n\nNo puedo confirmar un guardado en recuerdos; el análisis no se promueve a conocimiento.";
            if(illustrate && current(generation)){
                salve.sketch.SketchLibrary library=salve.sketch.Sketches.library(m.context);
                if(library!=null)told=salve.sketch.StoryIllustrator.annotate(told,library,false);
            }
            for(int waited=0;waited<1800 && current(generation) && m.leyendoEnVozAlta();waited++)Thread.sleep(1000);
            speak(generation,told);
        }catch(InterruptedException stopped){Thread.currentThread().interrupt();}
        catch(Exception failure){
            Log.w(MotorConversacional.TAG,"Lectura interrumpida: "+failure.getClass().getSimpleName());
            speak(generation,"No terminé el análisis de «"+title+"». No puedo confirmar el guardado.");
        }
    }

    /** «¿Qué cuentos tienes?» y «léeme el cuento de …». @return respuesta, o null si no es eso */
    String comandoCuentos(String entrada) {
        java.util.regex.Matcher selected=java.util.regex.Pattern.compile(
                "(?iu)^l[eé]eme el cuento por ID ([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$").matcher(entrada.trim());
        boolean byId=selected.matches();
        if (!byId && DocumentReading.asksForStoryList(entrada)) return abrirRepertorio();
        String wanted=byId?selected.group(1):DocumentReading.storyToRetell(entrada);
        if(wanted==null)return null;
        long generation=m.privateSessionGeneration();
        if(!current(generation))return "Necesito verificar al propietario para abrir sus cuentos.";
        if(!shelf().available())return "No pude abrir el repertorio; conservo su archivo para recuperación.";
        if(!byId && shelf().ambiguous(wanted))return "Hay varias obras que coinciden. Elige la obra exacta en el repertorio de cuentos.";
        StoryShelf.Story story=byId?shelf().byId(wanted):shelf().find(wanted);
        if(story==null)return byId?"Esa obra ya no está disponible. Vuelve a abrir el repertorio.":null;
        String text=leerTexto(story.file);
        if(!current(generation))return null;
        if(text==null)return "La obra está en el índice, pero no pude abrir el texto original.";
        String shown=text.length()>8000?text.substring(0,8000).trim()+"…\n\n(Es largo: te he leído el principio.)":text.trim();
        salve.sketch.SketchLibrary library=salve.sketch.Sketches.library(m.context);
        return "«"+story.title+"»\n\n"+(library==null?shown:salve.sketch.StoryIllustrator.annotate(shown,library,false));
    }

    /** Manual save refers only to the actual completed creative event in this authorization generation. */
    synchronized String guardarCuentoContado(String entrada,java.util.List<salve.core.conversation.ChatMessage> historial) {
        String pedido=salve.core.reading.ToldStory.saveRequest(entrada);
        if(pedido==null)return null;
        long generation=m.privateSessionGeneration();
        if(!current(generation))return "Necesito verificar al propietario antes de guardar.";
        if(lastGenerated==null || lastGenerated.generation!=generation)
            return "No encuentro un cuento completo generado en esta sesión. Pídeme uno y después dime «guarda ese cuento».";
        if(generatedSaved!=null){
            if(!pedido.isEmpty() && !salve.core.reading.DocumentReading.normalize(pedido).equals(salve.core.reading.DocumentReading.normalize(generatedSaved.title))){
                String antes=generatedSaved.title;
                if(!shelf().rename(generatedSaved,pedido,()->current(generation)))
                    return "No pude confirmar ese cambio de nombre (puede existir otra obra con ese título). El original no se sobrescribe.";
                generatedSaved=shelf().byId(generatedSaved.id);
                return "Ya lo tenía guardado como «"+antes+"»; ahora se llama «"+pedido+"».";
            }
            return "Ya está guardado en el repertorio como «"+generatedSaved.title+"».";
        }
        String title=pedido.isEmpty()?lastGenerated.title:pedido;
        generatedSaved=guardarContado(title,lastGenerated.text,true,generation);
        return generatedSaved==null?"No he podido confirmar el guardado del cuento.":"Guardado en mi repertorio: «"+generatedSaved.title+"».";
    }

    /** Called only by the controller on a completed creative result, never by JSON/model prose. */
    synchronized void guardarSiEsCuento(String entrada,String respuesta,java.util.List<salve.core.conversation.ChatMessage> historial) {
        long generation=m.privateSessionGeneration();
        if(!current(generation))return;
        salve.core.reading.ToldStory.Generated generated=salve.core.reading.ToldStory.completed(entrada,respuesta,historial,generation);
        if(generated==null)return;
        lastGenerated=generated;
        generatedSaved=guardadoIgual(generated.text,generation);
        if(generatedSaved==null)generatedSaved=guardarContado(generated.title,generated.text,false,generation);
    }

    private StoryShelf.Story guardarContado(String title,String text,boolean requested,long generation) {
        if(!current(generation))return null;
        String file=guardarTexto(text,generation);
        if(file==null || !current(generation))return null;
        StoryShelf.Story story=shelf().addTold(title,salve.core.reading.ToldStory.summary(text),file,()->current(generation));
        if(story==null){
            if(shelf().available() && current(generation))new File(new File(m.context.getFilesDir(),"library"),file).delete();
            return null;
        }
        if(current(generation)){
            m.memoria.guardarRecuerdo((requested?"Por petición explícita":"Archivo automático")+" guardó en el repertorio el cuento «"+
                    story.title+"» (ID "+story.id+"): "+story.summary,"neutro",7,
                    java.util.Arrays.asList("cuento","mi_cuento",requested?"guardado_solicitado":"archivo_automatico"));
            if(m.memoria.confirmarPersistenciaPendiente() && current(generation))m.mind().indexNewMemoriesAsync();
        }
        if(current(generation))m.registrarAccion(salve.core.mind.SelfActionLog.Kind.READ,"cuento archivado","texto e índice locales confirmados");
        return current(generation)?story:null;
    }

    private StoryShelf.Story guardadoIgual(String text,long generation) {
        List<StoryShelf.Story> all=shelf().all();
        for(int i=all.size()-1,n=0;i>=0 && n<20;i--){
            if(!current(generation))return null;
            StoryShelf.Story s=all.get(i);
            if(!s.told)continue;
            n++;
            String saved=leerTexto(s.file);
            if(saved!=null && saved.trim().equals(text.trim()))return s;
        }
        return null;
    }

    /** «Repertorio de cuentos»: abre el panel para elegir uno. */
    String abrirRepertorio() {
        long generation=m.privateSessionGeneration();
        if(!current(generation))return "Necesito verificar al propietario para abrir sus cuentos.";
        if(!shelf().available())return shelf().describe();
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

    private String guardarTexto(String text,long generation) {
        return salve.core.reading.DocumentArchive.write(new File(m.context.getFilesDir(),"library"),text,()->current(generation));
    }

    private String leerTexto(String file) {
        return salve.core.reading.DocumentArchive.read(new File(m.context.getFilesDir(),"library"),file);
    }

    /** «El_dragon-final.pdf» → «El dragon final». */
    static String cleanTitle(String name) {
        String t = name == null ? "" : FastText.collapseSpaces(REGEX_6.matcher(REGEX_5.matcher(REGEX_4.matcher(name).replaceAll("")).replaceAll("")).replaceAll(" ")).trim();
        return t.isEmpty() ? "el documento" : t;
    }
}
