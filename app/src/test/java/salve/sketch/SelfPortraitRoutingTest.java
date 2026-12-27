package salve.sketch;

import static org.junit.Assert.*;
import org.junit.Test;

public class SelfPortraitRoutingTest {
    private static final String ACTUAL="Me parece una idea genial, Salve. Dibuja una representacion sencilla de esa transicion de un recuerdo sensorial a una idea nueva, usando tu propia imaginacion.";
    private static void notPortrait(String input,String analyzed){
        assertFalse(input,SelfPortraitRequest.of(input,analyzed).any());
    }
    private static void salveOnly(String input){
        SelfPortraitRequest p=SelfPortraitRequest.of(input,"");
        assertTrue(input,p.salve);assertFalse(input,p.bryan);
    }
    private static void bryanOnly(String input){
        SelfPortraitRequest p=SelfPortraitRequest.of(input,"");
        assertFalse(input,p.salve);assertTrue(input,p.bryan);
    }
    @Test public void actualSensoryMemoryDrawingDoesNotAuthorizeAPortrait() throws Exception {
        notPortrait(ACTUAL,"representacion sencilla transicion recuerdo");
        SketchRequest r=SketchRequest.parse(ACTUAL,SketchTestAssets.library());
        assertEquals(SketchRequest.Kind.UNKNOWN,r.kind);
        assertEquals("representacion sencilla transicion recuerdo",r.unknown);
        assertNull(r.scene);
        assertFalse(SelfPortraitRequest.of(ACTUAL, r.unknown).any());
    }
    @Test public void namesAsVocativesOrOtherContextAreNotTheObject(){
        for(String input:new String[]{
                "Salve, dibuja un gato", "Dibuja, Salve, un gato", "Dibuja Salve, un gato",
                "Dibuja un regalo para Bryan", "Bryan dice que dibujes un árbol",
                "Dibuja una representación de un recuerdo, usando tu propia imaginación",
                "Salve, dibuja lo que quieras, tu misma puedes elegir",
                "Dibuja el nombre de Salve en un cartel", "Dibuja a mi madre",
                "Dibuja los dos", "Dibuja tu retrato de una casa", "Dibuja mi retrato de un gato",
                "Dibuja un cartel que diga «dibújate»", "Dibuja un paisaje, no un autorretrato",
                "No quiero que te dibujes", "No dibujar a Salve"}){
            notPortrait(input,"salve");
            notPortrait(input,"Bryan");
        }
    }
    @Test public void explicitSalvePortraitsStillUseTheirOwnTarget(){
        for(String input:new String[]{"Dibújate","Dibuja a Salve","Dibuja tu rostro",
                "Dibuja tu cuerpo astral","Dibuja tu propia figura","Dibuja tu cara, Salve",
                "Haz un autorretrato","Hazte un autorretrato","Dibuja un retrato de Salve",
                "Dibuja, Salve, tu rostro","Quiero que te dibujes","Dibuja a ti misma de perfil"})
            salveOnly(input);
    }
    @Test public void explicitBryanPortraitsStillWorkAndGenericTogetherDoesNotAddSalve(){
        for(String input:new String[]{"Dibújame a mí","Dibuja a Bryan","Dibuja mi retrato",
                "Haz un retrato de Bryan","Dibuja a Bryan con dos gatos juntos"})
            bryanOnly(input);
    }
    @Test public void bothRequireAnExplicitSecondTargetOrJointPortrait(){
        for(String input:new String[]{"Dibuja a Salve y a Bryan","Dibújame a mí y a ti juntos",
                "Dibujame a mí y s ti juntos","Dibújate y a mí","Dibuja a nosotros juntos",
                "Dibuja tú y yo"}){
            SelfPortraitRequest p=SelfPortraitRequest.of(input,"");
            assertTrue(input,p.together());
        }
        notPortrait("Dibuja dos gatos juntos","gatos");
        notPortrait("Dibújate un castillo","castillo");
    }
    @Test public void parserPreservesExplicitPortraitSubjectsAndOrdinaryDrawings() throws Exception {
        SketchLibrary library=SketchTestAssets.library();
        assertEquals(SketchRequest.Kind.SELF,SketchRequest.parse("Dibújate",library).kind);
        assertEquals(SketchRequest.Kind.SELF,SketchRequest.parse("Dibuja tu cuerpo",library).kind);
        for(String input:new String[]{"Dibuja a Salve","Dibuja tu rostro","Dibuja a Bryan","Dibuja a Salve y a Bryan"}){
            SketchRequest r=SketchRequest.parse(input,library);
            assertEquals(input,SketchRequest.Kind.UNKNOWN,r.kind);
            assertTrue(input,SelfPortraitRequest.of(input,r.unknown).any());
        }
        SketchRequest ordinary=SketchRequest.parse("Salve, dibuja un gato",library);
        assertEquals(SketchRequest.Kind.DRAW,ordinary.kind);
        assertFalse(ordinary.scene.isSelfPortrait());
        assertNotEquals(SketchRequest.Kind.SELF,SketchRequest.parse("Dibuja un paisaje sin autorretrato",library).kind);
    }
}
