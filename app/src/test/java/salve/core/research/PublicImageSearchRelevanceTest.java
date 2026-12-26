package salve.core.research;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.WikipediaResearchClient;

public class PublicImageSearchRelevanceTest {
    @Test public void searchForTheAnimalNotForPresentationWords(){
        assertEquals("que es una iguana",PublicVisualResearch.evidenceQuestion("Qué es una iguana y enséñame una foto real."));
        assertEquals("que es una iguana",PublicVisualResearch.evidenceQuestion("Qué es una iguana con una foto real"));
        String analysis="Investiga la Luna. Analiza una imagen pública en https://example.org/luna";
        assertEquals(analysis,PublicVisualResearch.evidenceQuestion(analysis));
        String only="Enséñame una foto real de una iguana";
        assertEquals(only,PublicVisualResearch.evidenceQuestion(only));
    }
    @Test public void stockCatalogIsNotAnExplanationOfTheSpecies(){
        assertTrue(ResearchSourceQuality.asksExplanation("Qué es una iguana"));
        assertTrue(ResearchSourceQuality.imageCatalog("44.183 fotos de Iguana Real - catálogo","disponibles en varios formatos y estilos"));
        assertFalse(ResearchSourceQuality.imageCatalog("Iguanas: características","Las iguanas son reptiles herbívoros."));
        assertFalse(ResearchSourceQuality.asksExplanation("Muéstrame fotos de stock de iguanas"));
        assertFalse(ResearchSourceQuality.definitionEvidence("Qué es una iguana","Derechos en una gran variedad de formatos y estilos."));
        assertTrue(ResearchSourceQuality.definitionEvidence("Qué es una iguana","Las iguanas son reptiles de clima tropical."));
    }
    @Test public void misleadingGalleryCaptionCannotOverrideDescriptiveFileName(){
        String query="Que es una iguana y ensename una foto real";
        WikipediaResearchClient.Page page=new WikipediaResearchClient.Page("https://example.org/iguana","Las iguanas son reptiles.",200,300,"Iguana");
        page.images.addAll(PublicWebImage.extract("<img src='/dragon-barbudo.jpg' alt='Fotos de iguana real'>",page.url));
        List<PublicResearchCoordinator.Source> sources=Collections.singletonList(new PublicResearchCoordinator.Source(1,page.url,page.text));
        assertNull(PublicVisualResearch.selectForDisplay(query,Collections.singletonList(page),sources));
        page.images.addAll(PublicWebImage.extract("<img src='/iguana-verde.jpg' alt='Iguana verde'>",page.url));
        assertEquals("https://example.org/iguana-verde.jpg",PublicVisualResearch.selectForDisplay(query,Collections.singletonList(page),sources).image.imageUrl);
    }
    @Test public void literalButIrrelevantQuoteCannotBecomeEvidenceOfTheDefinition(){
        String irrelevant="Derechos disponibles en varios formatos y estilos.";
        String fact="Las iguanas son reptiles tropicales.";
        WikipediaResearchClient.Page bad=new WikipediaResearchClient.Page("https://example.org/catalogo",irrelevant,200,300,"Iguana");
        WikipediaResearchClient.Page good=new WikipediaResearchClient.Page("https://example.net/reptiles",fact,200,300,"Iguanas");
        PublicResearchCoordinator c=new PublicResearchCoordinator((query,stop)->new WikipediaResearchClient.ResearchBatch(
                WikipediaResearchClient.Status.COMPLETE,Arrays.asList(bad,good),0),(phase,prompt)->{
            if(phase==PublicResearchCoordinator.Phase.QUERY)return salve.core.ModelResult.success(
                "{\"objective\":\"Definir iguana\",\"subject\":\"iguana\",\"person\":false,\"goals\":[\"definición\"],\"queries\":[\"iguana\"]}",0);
            if(phase==PublicResearchCoordinator.Phase.ANALYZE){
                com.google.gson.JsonObject note=new com.google.gson.JsonObject();note.addProperty("relevant",true);
                note.addProperty("identity","not_applicable");note.addProperty("identity_quote","");
                com.google.gson.JsonArray quotes=new com.google.gson.JsonArray();quotes.add(prompt.contains("example.org/catalogo")?irrelevant:fact);note.add("quotes",quotes);
                return salve.core.ModelResult.success(note.toString(),0);
            }
            assertFalse(prompt.contains(irrelevant));
            return salve.core.ModelResult.success("Las iguanas son reptiles tropicales [1].",0);
        },5000);
        PublicResearchCoordinator.Result result=c.runConversation("Que es una iguana",()->false);
        assertEquals(1,result.sources.size());assertEquals(good.url,result.sources.get(0).url);
    }
    @Test public void opaqueFilenameDoesNotPretendToContradictARelevantCaption(){
        WikipediaResearchClient.Page page=new WikipediaResearchClient.Page("https://example.org/luna","La Luna vista desde la Tierra.",200,300,"Luna");
        page.images.addAll(PublicWebImage.extract("<img src='/LunarNearside.jpeg' alt='Imagen de la Luna contra un fondo negro'>",page.url));
        assertNotNull(PublicVisualResearch.select("Analiza una imagen de la Luna",Collections.singletonList(page),Collections.emptyList()));
    }
}
