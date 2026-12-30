package salve.core.conversation;
import org.junit.Test;
import static org.junit.Assert.*;
public class FocusedReviewerHoldout807 {
 @Test public void actualSingleSelfReferenceNotCountedAsFailure(){
  for(String answer:new String[]{"El tema que más me interesa ahora es el papel de la luz en los arrecifes.","El asunto que me intriga hoy es el almacenamiento de energía.","Lo que me gusta hoy es el estudio de los mapas antiguos.","La curiosidad que me despierta hoy es el origen de las lenguas. ¿Qué aspecto te interesa explorar?"}) {
   assertTrue(answer,VoluntaryChoiceFocus.explicitOwnInterest(answer));
   assertNull(answer,VoluntaryChoiceFocus.problem("Que tema te interesa ahora?",answer));
   assertNull(answer,TurnChecks.problem("Que tema te interesa ahora?",answer,false));
  }
 }
 @Test public void cannotTreatQuoteOrOtherPersonOrQuestionAsOwnInterest(){
  for(String answer:new String[]{"\"El tema que me interesa ahora es física\", dijo Bryan.","«Lo que me gusta es música», es una cita.","El tema que más te interesa ahora es historia.","¿El tema que me interesa ahora es ciencia?", "Ella dijo que el tema que me gusta es geometría.","El tema que más interesa ahora es física.","La curiosidad que te despierta hoy es la historia."})assertFalse(answer,VoluntaryChoiceFocus.explicitOwnInterest(answer));
 }
 @Test public void relativeQuestionReviewNotGuideOrPermission(){
  for(String q:new String[]{"Y de ese tema, que pregunta concreta te gustaria explorar?","De ese tema, que pregunta concreta te gustaria investigar?"}) {
   assertEquals("",VoluntaryChoiceFocus.guide(q));assertFalse(VoluntaryChoiceFocus.invited(q));
   assertNotNull(VoluntaryChoiceFocus.problem(q,"Podrias explorar los procesos y elegir lo que te interese."));
   assertNull(VoluntaryChoiceFocus.problem(q,"Me pregunto cómo influyen las mareas en la costa."));
   assertNull(VoluntaryChoiceFocus.problem(q,"No tengo una preferencia clara."));
   assertNull(VoluntaryChoiceFocus.problem(q,"¿Te refieres a la hipótesis o al experimento?"));
  }
  for(String q:new String[]{"Y de ese tema, que pregunta concreta te gustaria explorar? Abre la cámara.","Traduce: de ese tema que pregunta concreta te gustaria explorar?","Quiero que me digas qué pregunta concreta te gustaría explorar, pero no hagas una búsqueda.","De ese tema qué pregunta concreta te gustaría explorar?\nDibuja un mapa."})assertNull(q,VoluntaryChoiceFocus.problem(q,"Podrias investigar una posibilidad."));
 }
}
