package salve.core.conversation;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class HtmlPageDraftTest {
    @Rule public TemporaryFolder tmp=new TemporaryFolder();

    private static String page(String title,String content) {
        return "<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\"><title>"
                + title + "</title></head><body>" + content + "</body></html>";
    }

    @Test public void actualModelBriefIsExplicitAndNotConversation() {
        assertEquals("una ficha de Marte",HtmlPageDraft.brief("Salve, crea una página HTML: una ficha de Marte"));
        assertEquals("sobre geometría",HtmlPageDraft.brief("Genera un archivo HTML sobre geometría"));
        assertEquals("un ejemplo",HtmlPageDraft.brief("Crea una página web en HTML: un ejemplo"));
        assertEquals("",HtmlPageDraft.brief("Crea una página HTML: no generes nada, solo conversemos."));
        assertEquals("",HtmlPageDraft.brief("¿Cómo crear una página HTML?"));
        assertEquals("",HtmlPageDraft.brief("La frase es «crea una página HTML: ejemplo»"));
        assertEquals("",HtmlPageDraft.brief("No crees una página HTML."));
        assertTrue(HtmlPageDraft.prompt("una ficha de Marte", "Título inválido.").contains("una ficha de Marte"));
        assertTrue(HtmlPageDraft.prompt("una ficha de Marte", "Título inválido.").contains("Título inválido."));
    }

    @Test public void draftIsNotAFileUntilExplicitWriteAndReceiptMatchesActualBytes() throws Exception {
        File root=tmp.newFolder();
        String html=page("Guía de Marte","<main><h1>Marte</h1><p>El planeta rojo.</p><ul><li>Rocas</li></ul></main>");
        HtmlPageDraft.Draft draft=HtmlPageDraft.parse(html);
        assertEquals("Guía de Marte",draft.title);
        assertTrue(draft.filename.matches("guia-de-marte-[a-f0-9]{12}\\.html"));
        assertFalse(new File(root,HtmlPageDraft.DIRECTORY).exists());
        HtmlPageDraft.Receipt receipt=HtmlPageDraft.write(root,draft);
        File file=HtmlPageDraft.verifiedFile(root,receipt);
        assertTrue(file.isFile());
        assertEquals(file.getName(),receipt.filename);
        assertEquals(html,HtmlPageDraft.read(root,receipt));
        assertEquals(html.getBytes(StandardCharsets.UTF_8).length,receipt.bytes);
        assertEquals(draft.sha256,receipt.sha256);
        assertEquals(receipt.sha256,HtmlPageDraft.restore(root,receipt.filename,receipt.sha256,receipt.bytes).sha256);
        assertThrows(IOException.class,() -> HtmlPageDraft.write(root,draft)); // no overwrite
        assertEquals(html,HtmlPageDraft.read(root,receipt));
    }

    @Test public void fileNameCannotContainTraversalAndReceiptsCannotForgePaths() throws Exception {
        HtmlPageDraft.Draft draft=HtmlPageDraft.parse(page("../../../Mi archivo: 🌙", "<p>Una página.</p>"));
        assertTrue(draft.filename.matches("mi-archivo-[a-f0-9]{12}\\.html"));
        File root=tmp.newFolder();
        HtmlPageDraft.Receipt receipt=HtmlPageDraft.write(root,draft);
        assertThrows(IOException.class,() -> HtmlPageDraft.restore(root,"../"+receipt.filename,receipt.sha256,receipt.bytes));
        assertThrows(IOException.class,() -> HtmlPageDraft.restore(root,"/tmp/"+receipt.filename,receipt.sha256,receipt.bytes));
        assertThrows(IOException.class,() -> HtmlPageDraft.restore(root,receipt.filename,"0".repeat(64),receipt.bytes));
        assertThrows(IOException.class,() -> HtmlPageDraft.restore(root,receipt.filename,receipt.sha256,receipt.bytes+1));
        Files.write(HtmlPageDraft.verifiedFile(root,receipt).toPath(),new byte[receipt.bytes]);
        assertThrows(IOException.class,() -> HtmlPageDraft.verifiedFile(root,receipt));
    }

    @Test public void localArchiveRestoresOnlyRealValidFilesAfterNewSession() throws Exception {
        File root=tmp.newFolder();
        assertTrue(HtmlPageDraft.list(root).isEmpty());
        HtmlPageDraft.Receipt good=HtmlPageDraft.write(root,HtmlPageDraft.parse(page("Luna","<h1>Luna</h1>")));
        HtmlPageDraft.Receipt bad=HtmlPageDraft.write(root,HtmlPageDraft.parse(page("Marte","<h1>Marte</h1>")));
        Files.write(HtmlPageDraft.verifiedFile(root,bad).toPath(),"<script>bad</script>".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(root,"unrelated.html").toPath(),page("Ajeno","<p>contenido</p>").getBytes(StandardCharsets.UTF_8));
        java.util.List<HtmlPageDraft.Receipt> files=HtmlPageDraft.list(root);
        assertEquals(1,files.size()); assertEquals(good.filename,files.get(0).filename);
        assertTrue(HtmlPageDraft.listRequested("Muéstrame mis archivos HTML"));
        assertFalse(HtmlPageDraft.listRequested("¿Dónde se guardan mis archivos HTML?"));
    }

    @Test public void activeContentExternalReferencesAndMalformedDocumentsAreRejected() {
        for(String body:new String[]{
                "<script>alert(1)</script><p>texto</p>",
                "<p onclick=\"alert(1)\">texto</p>",
                "<img src=\"https://example.org/a.png\">",
                "<a href=\"https://example.org\">texto</a>",
                "<form action=\"https://example.org\"><p>texto</p></form>",
                "<svg><foreignObject>texto</foreignObject></svg>",
                "<style>@import 'https://example.org/x.css';</style><p>texto</p>",
                "<iframe srcdoc=\"test\"></iframe>",
                "<p>sin cierre",
                "<p>&nbsp;</p>",
                "<p>texto</p></body><body><p>otro</p>"})
            assertThrows(body,IllegalArgumentException.class,() -> HtmlPageDraft.parse(page("Título",body)));
        assertThrows(IllegalArgumentException.class,() -> HtmlPageDraft.parse(page("","<p>contenido</p>")));
        assertThrows(IllegalArgumentException.class,() -> HtmlPageDraft.parse(page("Título","<p>contenido</p>").replace("<meta charset=\"utf-8\">","<meta http-equiv=\"refresh\" content=\"0;url=https://example.org\">")));
        assertThrows(IllegalArgumentException.class,() -> HtmlPageDraft.parse(page("Título","<p>"+"x".repeat(17000)+"</p>")));
    }
}
