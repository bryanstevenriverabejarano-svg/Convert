package salve.core.research;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;
import salve.core.WikipediaResearchClient;

public class PublicImagePreviewPolicyTest {
    private static RecentPublicVisualReference.Item image(AtomicLong time){
        byte[] bytes=new byte[12];bytes[0]=(byte)255;bytes[1]=(byte)216;bytes[2]=(byte)255;
        RecentPublicVisualReference ref=new RecentPublicVisualReference(time::get);
        ref.remember(new PublicWebImage.Raster("https://example.org/iguana","https://example.org/iguana.jpg","image/jpeg",bytes),"Iguana");
        return ref.latest();
    }
    @Test public void cacheHasBoundedCapacityExpirationAndExactOpaqueKeys(){
        AtomicLong time=new AtomicLong(100);
        TransientPublicImagePreview.Cache cache=new TransientPublicImagePreview.Cache(time::get);
        RecentPublicVisualReference.Item item=image(time);
        String first=cache.remember(item),second=cache.remember(item),third=cache.remember(item),fourth=cache.remember(item);
        assertNull(cache.resolve(first));assertSame(item,cache.resolve(second));assertSame(item,cache.resolve(third));assertSame(item,cache.resolve(fourth));
        assertNull(cache.resolve("https://example.org/iguana.jpg"));
        assertEquals(TransientPublicImagePreview.TTL_MS+1,cache.remainingMillis(fourth));
        time.addAndGet(TransientPublicImagePreview.TTL_MS+1);assertNull(cache.resolve(fourth));assertEquals(0,cache.remainingMillis(fourth));
    }
    @Test public void controllerTagCannotBecomePathOrPersistedText(){
        String key="0123456789abcdef0123456789abcdef", tag=PublicImagePreviewProtocol.tag(key);
        assertEquals("",PublicImagePreviewProtocol.tag("https://example.org/a.jpg"));
        List<String[]> segments=PublicImagePreviewProtocol.segments("Descripción\n"+tag+"\nFuente");
        assertEquals(3,segments.size());assertEquals("image",segments.get(1)[0]);assertEquals(key,segments.get(1)[1]);
        assertFalse(PublicImagePreviewProtocol.strip("Descripción\n"+tag).contains(key));
        String literal=PublicImagePreviewProtocol.literalText(tag);
        assertTrue(PublicImagePreviewProtocol.segments(literal).stream().noneMatch(s->"image".equals(s[0])));
    }
    @Test public void onlyExplicitSaveCreatesIntentAndNegationWins(){
        assertEquals(ResearchSaveIntent.Mode.NONE,ResearchSaveIntent.followUp("Busca información de la iguana"));
        assertEquals(ResearchSaveIntent.Mode.NONE,ResearchSaveIntent.followUp("No guardes la foto"));
        assertEquals(ResearchSaveIntent.Mode.NONE,ResearchSaveIntent.followUp("Guarda mi foto"));
        assertEquals(ResearchSaveIntent.Mode.NONE,ResearchSaveIntent.followUp("Guarda una foto de Marte"));
        assertEquals(ResearchSaveIntent.Mode.IMAGE,ResearchSaveIntent.followUp("Guarda esta imagen"));
        assertEquals(ResearchSaveIntent.Mode.IMAGE,ResearchSaveIntent.followUp("Y guarda esta imagen"));
        assertEquals(ResearchSaveIntent.Mode.TEXT,ResearchSaveIntent.followUp("Recuerda esta investigación"));
        assertEquals(ResearchSaveIntent.Mode.BOTH,ResearchSaveIntent.followUp("Guarda esto en tus recuerdos"));
        assertEquals(ResearchSaveIntent.Mode.TEXT,ResearchSaveIntent.initial("iguana y guarda esta investigación"));
        assertEquals("iguana",ResearchSaveIntent.searchOnly("iguana y guarda esta investigación"));
    }
    @Test public void explicitDisplayAndAdjacentSaveRouteWithoutOrdinarySearch(){
        ResearchConversation conversation=new ResearchConversation();
        assertEquals(ResearchConversation.Kind.SEARCH,conversation.route("Qué es una iguana y enséñame una foto real",Collections.emptyList()).kind);
        conversation.complete("iguana","Resultado");
        assertEquals(ResearchConversation.Kind.SAVE,conversation.route("Guarda esta imagen",Collections.emptyList()).kind);
        conversation.beforeTurn("Dibuja un castillo"); // May be handled before research routing.
        assertEquals(ResearchConversation.Kind.NONE,conversation.route("Guarda esta imagen",Collections.emptyList()).kind);
        conversation.complete("iguana","Resultado");
        conversation.route("Hola",Collections.emptyList());
        assertEquals(ResearchConversation.Kind.NONE,conversation.route("Guarda esta imagen",Collections.emptyList()).kind);
    }
    @Test public void photoOnlyRequiresAWholeDisplayRequestNotOtherResearchOrSave(){
        for(String q:new String[]{"Muéstrame una foto real de una iguana.",
                "Enséñame una foto de un glaciar", "Muestra una imagen pública del océano", "una foto real de un girasol"})
            assertTrue(q,PublicVisualResearch.displayOnly(q));
        ResearchConversation conversation=new ResearchConversation();
        ResearchConversation.Route route=conversation.route("Busca en internet una foto real de una iguana",Collections.emptyList());
        assertEquals(ResearchConversation.Kind.SEARCH,route.kind);
        assertTrue(route.question,PublicVisualResearch.displayOnly(route.question));
        for(String q:new String[]{"Qué es una iguana y enséñame una foto real", "Muestra una foto real de una iguana y describe sus colores",
                "Analiza una imagen pública de un glaciar", "Muestra una foto real de mi hermano", "No muestres una foto real de una iguana",
                "Muestra una foto real de una iguana y guarda esta imagen", "Muestra una foto real de una iguana. Explica qué come.",
                "Muestra una foto real de https://example.org/a.jpg", "Traduce: muéstrame una foto real de un glaciar", "Información del glaciar con una foto"})
            assertFalse(q,PublicVisualResearch.displayOnly(q));
    }
    @Test public void actualRecoveryReplacesOnlyPureTextButNeverClaimsVisualObservationOrRenderedCard(){
        byte[] bytes=new byte[12];bytes[0]=(byte)255;bytes[1]=(byte)216;bytes[2]=(byte)255;
        PublicWebImage.Raster raster=new PublicWebImage.Raster("https://example.org/iguana","https://example.org/iguana.jpg","image/jpeg",bytes);
        String preceding="El texto de la página no proporciona una imagen directamente.";
        String suffix="\nImagen pública: imagen recuperada.\nFuente: https://example.org/iguana";
        PublicVisualResearch.ImageDelivery ready=PublicVisualResearch.ImageDelivery.recovered(suffix,raster,true);
        String compact=ready.combine(preceding,true);
        assertTrue(compact.contains("He preparado su vista temporal"));
        assertTrue(compact.contains(raster.pageUrl));
        assertFalse(compact.contains(preceding));
        assertFalse(compact.contains("he visto"));
        assertFalse(compact.contains("mostrada"));
        assertFalse(compact.contains(raster.imageUrl));
        assertEquals(preceding+suffix,ready.combine(preceding,false));
        String link=PublicVisualResearch.ImageDelivery.recovered(suffix,raster,false).combine(preceding,true);
        assertTrue(link.contains("No pude preparar su vista temporal"));
        assertTrue(link.contains(raster.imageUrl));
        assertFalse(link.contains("He preparado su vista temporal"));
        for(PublicVisualResearch.Failure failure:PublicVisualResearch.Failure.values()){
            PublicVisualResearch.ImageDelivery missing=PublicVisualResearch.ImageDelivery.failure("\nImagen pública: ",false,failure);
            String failureOnly=missing.combine(preceding,true);
            assertFalse(failureOnly.contains("He recuperado"));
            assertFalse(failureOnly.contains("He preparado"));
            assertFalse(failureOnly.contains(preceding));
            assertEquals(preceding,missing.combine(preceding,false));
        }
        PublicVisualResearch.ImageDelivery explicit=PublicVisualResearch.ImageDelivery.failure("\nImagen pública: ",true,PublicVisualResearch.Failure.NOT_FOUND);
        assertEquals(preceding+"\nImagen pública: no encontré una imagen relevante en las páginas consultadas.",explicit.combine(preceding,false));
    }

    @Test public void ordinaryDisplayRequiresValidatedRelevantSourceAndRespectsNoPhoto(){
        WikipediaResearchClient.Page relevant=new WikipediaResearchClient.Page("https://example.org/iguana","La iguana es un reptil",200,300,"Iguana");
        relevant.images.addAll(PublicWebImage.extract("<img src='/iguana.jpg' alt='Iguana verde'>", relevant.url));
        WikipediaResearchClient.Page unrelated=new WikipediaResearchClient.Page("https://example.org/otro","Otra noticia",200,300,"Otra noticia");
        unrelated.images.addAll(PublicWebImage.extract("<img src='/otra.jpg' alt='Otra noticia'>",unrelated.url));
        List<WikipediaResearchClient.Page> pages=Arrays.asList(unrelated,relevant);
        List<PublicResearchCoordinator.Source> verified=Collections.singletonList(new PublicResearchCoordinator.Source(1,relevant.url,relevant.text));
        assertNull(PublicVisualResearch.selectForDisplay("Investiga la iguana",pages,Collections.emptyList()));
        assertEquals(relevant.url,PublicVisualResearch.selectForDisplay("Investiga la iguana",pages,verified).page.url);
        assertNull(PublicVisualResearch.selectForDisplay("Investiga la iguana sin fotos",pages,verified));
        assertNull(PublicVisualResearch.selectForDisplay("Investiga la iguana, no quiero que muestres fotos",pages,verified));
        assertNull(PublicVisualResearch.selectForDisplay("Investiga mi iguana",pages,verified));
        assertNull(PublicVisualResearch.select("Investiga la iguana",pages,verified)); // display alone never invokes visual inference
        assertNotNull(PublicVisualResearch.selectForDisplay("Enséñame una foto real de una iguana",pages,Collections.emptyList()));
        relevant.images.clear();
        assertEquals(relevant.url,PublicVisualResearch.candidatePage("Investiga la iguana",pages,verified).url);
        assertNull(PublicVisualResearch.candidatePage("Investiga la iguana",pages,Collections.emptyList()));
    }
}
