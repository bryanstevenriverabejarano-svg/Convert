package salve.avatar;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import static org.junit.Assert.*;

public final class AvatarWardrobeRepositoryTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private AvatarDesignRequest design(String name, boolean wear) {
        return AvatarDesignRequest.create(name, "pajamas", AvatarDesignSpec.Palette.ORIGINAL, AvatarDesignSpec.Pattern.NONE, wear);
    }
    @Test public void createWearAndRestartRecoverTheExactRecipe() throws Exception {
        File file = new File(temp.getRoot(), "wardrobe.json");
        AvatarWardrobeRepository store = new AvatarWardrobeRepository(file);
        AvatarDesignSpec created = store.create(design("Noche", true));
        AvatarWardrobeRepository restarted = new AvatarWardrobeRepository(file);
        assertEquals(created.id, restarted.selected().id);
        assertEquals("pajamas", restarted.selected().template);
        assertEquals(AvatarDesignSpec.Palette.ORIGINAL, restarted.selected().palette);
        assertEquals(AvatarDesignSpec.Pattern.NONE, restarted.selected().pattern);
        assertEquals(5, restarted.list().size());
    }
    @Test public void creatingWithoutWearingPreservesSelection() throws Exception {
        AvatarWardrobeRepository store = new AvatarWardrobeRepository(new File(temp.getRoot(), "wardrobe.json"));
        AvatarDesignSpec first = store.create(design("Uno", true)); store.create(design("Dos", false));
        assertEquals(first.id, store.selected().id);
        store.select("original"); assertEquals("original", store.selected().id);
        store.select(first.id); assertEquals(first.id, store.selected().id);
    }
    @Test public void deletingSelectedDesignReturnsToOriginalAcrossRestart() throws Exception {
        File file = new File(temp.getRoot(), "wardrobe.json"); AvatarWardrobeRepository store = new AvatarWardrobeRepository(file);
        AvatarDesignSpec removed = store.create(design("Borrar", true)); store.delete(removed.id);
        AvatarWardrobeRepository restarted = new AvatarWardrobeRepository(file);
        assertEquals(AvatarDesignSpec.CORE_ID, restarted.selected().id); assertEquals(4, restarted.list().size());
    }
    @Test public void originalAndUnknownSelectionCannotBeDeletedOrSubstituted() throws Exception {
        AvatarWardrobeRepository store = new AvatarWardrobeRepository(new File(temp.getRoot(), "wardrobe.json"));
        try { store.delete("original"); fail(); } catch (IllegalArgumentException expected) { }
        try { store.select("00000000-0000-0000-0000-000000000000"); fail(); } catch (IllegalArgumentException expected) { }
        assertEquals(AvatarDesignSpec.CORE_ID, store.selected().id);
    }
    @Test public void duplicateNamesDoNotOverwriteExistingWork() throws Exception {
        AvatarWardrobeRepository store = new AvatarWardrobeRepository(new File(temp.getRoot(), "wardrobe.json"));
        AvatarDesignSpec first = store.create(design("Café", true));
        try { store.create(design(" CAFE\u0301 ", true)); fail(); } catch (IllegalArgumentException expected) { }
        assertEquals(first.id, store.selected().id); assertEquals(5, store.list().size());
    }
    @Test public void quotaIsEnforcedAndDeletionFreesCapacity() throws Exception {
        AvatarWardrobeRepository store = new AvatarWardrobeRepository(new File(temp.getRoot(), "wardrobe.json"));
        AvatarDesignSpec first = null;
        for (int i = 0; i < AvatarWardrobeRepository.MAX_DESIGNS; i++) {
            AvatarDesignSpec created = store.create(design("Diseño " + i, false)); if (first == null) first = created;
        }
        try { store.create(design("Extra", true)); fail(); } catch (IllegalArgumentException expected) { }
        assertEquals(AvatarDesignSpec.CORE_ID, store.selected().id);
        store.delete(first.id); store.create(design("Extra", true));
        assertEquals(AvatarWardrobeRepository.MAX_DESIGNS + 4, store.list().size());
    }
    @Test public void failedDiskWriteDoesNotAnnounceOrPublishANewDesign() throws Exception {
        File parent = new File(temp.getRoot(), "blocked"); File file = new File(parent, "wardrobe.json");
        AvatarWardrobeRepository store = new AvatarWardrobeRepository(file);
        Files.write(parent.toPath(), new byte[]{1});
        try { store.create(design("No guardado", true)); fail(); } catch (IOException expected) { }
        assertEquals(4, store.list().size()); assertEquals(AvatarDesignSpec.CORE_ID, store.selected().id);
    }
    @Test public void bundledOutfitsPersistAndCannotBeDeleted() throws Exception {
        File file = new File(temp.getRoot(), "wardrobe.json");
        AvatarWardrobeRepository store = new AvatarWardrobeRepository(file);
        assertEquals("Núcleo", store.selected().name);
        store.select(AvatarDesignSpec.SHIRO_ID);
        assertEquals("Shiro", new AvatarWardrobeRepository(file).selected().name);
        for (String id : new String[]{AvatarDesignSpec.CORE_ID, AvatarDesignSpec.KURO_ID, AvatarDesignSpec.SHIRO_ID}) {
            try { store.delete(id); fail(); } catch (IllegalArgumentException expected) { }
        }
    }
    @Test public void oldOriginalSelectionIsPreserved() throws Exception {
        File file = new File(temp.getRoot(), "wardrobe.json");
        Files.write(file.toPath(), "{\"version\":1,\"selected\":\"original\",\"designs\":[]}".getBytes(StandardCharsets.UTF_8));
        AvatarWardrobeRepository store = new AvatarWardrobeRepository(file);
        assertEquals(AvatarDesignSpec.ORIGINAL_ID, store.selected().id);
        store.select(AvatarDesignSpec.ORIGINAL_ID);
        assertEquals(AvatarDesignSpec.ORIGINAL_ID, new AvatarWardrobeRepository(file).selected().id);
    }
    @Test public void oldKuroSelectionIsPreserved() throws Exception {
        File file=new File(temp.getRoot(), "wardrobe.json");
        String old="{\"version\":2,\"selected\":\""+AvatarDesignSpec.KURO_ID+"\",\"designs\":[]}";
        Files.write(file.toPath(),old.getBytes(StandardCharsets.UTF_8));
        AvatarWardrobeRepository store=new AvatarWardrobeRepository(file);
        assertEquals(AvatarDesignSpec.KURO_ID,store.selected().id);
        store.select(AvatarDesignSpec.KURO_ID);
        assertEquals(AvatarDesignSpec.KURO_ID,new AvatarWardrobeRepository(file).selected().id);
        store.select(AvatarDesignSpec.CORE_ID);
        assertEquals(AvatarDesignSpec.CORE_ID,new AvatarWardrobeRepository(file).selected().id);
    }
    @Test public void legacyCustomSelectionAndRecipeRemainIntact() throws Exception {
        File file=new File(temp.getRoot(), "wardrobe.json");
        AvatarWardrobeRepository store=new AvatarWardrobeRepository(file);
        AvatarDesignSpec custom=store.create(design("Mi ropa",true));
        String saved=new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8).replace("\"color\":\"ORIGINAL\"","\"color\":\"LAVENDER\"").replace("\"pattern\":\"NONE\"","\"pattern\":\"STARS\"");
        Files.write(file.toPath(),saved.replace("\"version\":3","\"version\":2").getBytes(StandardCharsets.UTF_8));
        AvatarWardrobeRepository loaded=new AvatarWardrobeRepository(file);
        assertEquals(custom.id,loaded.selected().id);
        assertEquals(AvatarDesignSpec.Palette.LAVENDER,loaded.selected().palette);assertEquals(AvatarDesignSpec.Pattern.STARS,loaded.selected().pattern);
        assertEquals(5,loaded.list().size());
    }
    @Test public void canceledAtPublicationKeepsPriorBytesAndSelection() throws Exception {
        File file=new File(temp.getRoot(),"wardrobe.json");AvatarWardrobeRepository repo=new AvatarWardrobeRepository(file);
        AvatarDesignSpec original=repo.create(design("Primero",true));byte[] before=Files.readAllBytes(file.toPath());
        java.util.concurrent.atomic.AtomicInteger checks=new java.util.concurrent.atomic.AtomicInteger();
        try{repo.create(design("No publicar",true),()->checks.incrementAndGet()<2);fail();}catch(IOException expected){}
        assertArrayEquals(before,Files.readAllBytes(file.toPath()));assertEquals(original.id,repo.selected().id);
        assertEquals(2,checks.get());
    }
    @Test public void bundledNamesCannotBeInjectedDuringLoad()throws Exception{
        File file=new File(temp.getRoot(),"wardrobe.json");AvatarWardrobeRepository repo=new AvatarWardrobeRepository(file);
        repo.create(design("Uno",true));String valid=new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);
        for(String name:new String[]{"Kuro","Shiro","Núcleo","Vestido original"}){
            String damaged=valid.replace("Uno",name);Files.write(file.toPath(),damaged.getBytes(StandardCharsets.UTF_8));
            try{new AvatarWardrobeRepository(file);fail();}catch(IOException expected){}
            assertEquals(damaged,new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));
        }
    }
    @Test public void corruptPersistedFileIsPreservedForRecovery() throws Exception {
        File file = new File(temp.getRoot(), "wardrobe.json");
        String damaged = "{\"version\":1,\"selected\":\"original\",\"designs\":[],\"extra\":true}";
        Files.write(file.toPath(), damaged.getBytes(StandardCharsets.UTF_8));
        try { new AvatarWardrobeRepository(file); fail(); } catch (IOException expected) { }
        assertEquals(damaged, new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
    }
    @Test public void symbolicLinkCannotReadWardrobeFromAnotherLocation() throws Exception {
        File outside = new File(temp.getRoot(), "external.json");
        AvatarWardrobeRepository other = new AvatarWardrobeRepository(outside);
        other.select(AvatarDesignSpec.KURO_ID);
        File link = new File(temp.getRoot(),"link.json");
        Files.createSymbolicLink(link.toPath(),outside.toPath());
        assertThrows(IOException.class, () -> new AvatarWardrobeRepository(link));
        assertEquals(AvatarDesignSpec.KURO_ID,new AvatarWardrobeRepository(outside).selected().id);
    }
    @Test public void staleRepositoryCannotReplaceMoreRecentFile() throws Exception {
        File file = new File(temp.getRoot(), "wardrobe.json");
        AvatarWardrobeRepository first = new AvatarWardrobeRepository(file);
        AvatarWardrobeRepository stale = new AvatarWardrobeRepository(file);
        first.select(AvatarDesignSpec.KURO_ID);
        assertThrows(IOException.class, () -> stale.select(AvatarDesignSpec.SHIRO_ID));
        assertEquals(AvatarDesignSpec.KURO_ID,new AvatarWardrobeRepository(file).selected().id);
    }
}
