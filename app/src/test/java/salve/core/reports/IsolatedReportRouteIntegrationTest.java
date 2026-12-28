package salve.core.reports;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

/** Source-level route guards; no device/Android runtime or private data on the JVM host. */
public class IsolatedReportRouteIntegrationTest {
    private static String source(String name)throws Exception {
        Path p=Paths.get("src/main",name);
        if(!Files.exists(p))p=Paths.get("app/src/main",name);
        return new String(Files.readAllBytes(p),StandardCharsets.UTF_8);
    }
    private static String block(String s,String start,String end) {
        int a=s.indexOf(start),b=s.indexOf(end,a+start.length());
        assertTrue(start,a>=0);assertTrue(end,b>a);
        return s.substring(a,b);
    }
    @Test public void actualUiAndMotorRouteBeforeHistoryCommandsOrCloud()throws Exception {
        String activity=source("java/salve/presentation/ui/MainActivity.java");
        String send=block(activity,"private void procesarMensajeUsuario(","// «Te enseño");
        assertTrue(send.indexOf("IsolatedReportDraft.handles(mensaje)")<send.indexOf("HtmlGuestPreview.requested(limpio)"));
        String isolated=block(send,"if(salve.core.reports.IsolatedReportDraft.handles(mensaje))","if (salve.core.conversation.HtmlGuestPreview");
        assertTrue(isolated.contains("requestIsolatedPdf(mensaje,porVoz)"));
        assertTrue(isolated.contains("return;"));
        assertFalse(isolated.contains("appendMessage(false, limpio)"));
        assertFalse(isolated.contains("guardarEventoNube"));
        String motor=source("java/salve/core/MotorConversacional.java");
        String queue=block(motor,"private void encolarEntradaConLectura(","goalAutonomy.userActivity()");
        assertTrue(queue.indexOf("IsolatedReportDraft.handles(entrada)")<queue.indexOf("HtmlGuestPreview.requested(entrada)"));
        String direct=block(motor,"public void requestIsolatedPdf(","public void confirmIsolatedPdf(");
        assertTrue(direct.contains("memoryVerificationStamp"));
        assertTrue(direct.contains("SelfReport.authorized"));
        assertTrue(direct.contains("fictionalTurn(storyState(),header"));
        assertTrue(direct.contains("mesaInformeAislado.propose"));
        assertFalse(direct.contains("conversationSession.addUser"));
        assertFalse(direct.contains("ExecutionTrace"));
        assertFalse(direct.contains("runCognitiveTurn"));
        assertFalse(direct.contains("generateLocalResult"));
    }
    @Test public void actualOwnerConfirmationAndReceiptHaveSeparateLocalRoot()throws Exception {
        String activity=source("java/salve/presentation/ui/MainActivity.java");
        String dialog=block(activity,"private void showIsolatedPdfConfirmation(","private void closeIsolatedPdfConfirmation()");
        assertTrue(dialog.contains("memoryVerificationStamp"));
        assertTrue(dialog.contains("setSaveEnabled(false)"));
        assertTrue(dialog.contains("confirmIsolatedPdf(draft.id)"));
        assertTrue(dialog.contains("discardIsolatedPdf(draft.id)"));
        assertTrue(dialog.contains("180000L"));
        String desk=source("java/salve/core/IsolatedReportDesk.java");
        assertTrue(desk.contains("identity.privateAccess()"));
        assertTrue(desk.contains("flow.prepare(request,dispatchProof)"));
        assertTrue(desk.contains("flow.confirm(id"));
        assertTrue(desk.contains("saveLiteralConfirmed"));
        assertTrue(desk.contains("receipt.matches(directory)"));
        assertFalse(desk.contains("llm."));
        assertFalse(desk.contains("ExecutionTrace"));
        String writer=source("java/salve/core/reports/AutonomousReportWriter.java");
        String literal=writer.substring(writer.indexOf("saveLiteralConfirmed("));
        // The literal route delegates without an illustration; inspect the actual shared writer
        // rather than weakening the checks because the implementation moved to a new source file.
        assertTrue(literal.contains("return IsolatedReportWriter.save(context,body,null,current)"));
        assertFalse(literal.contains("ReportLibrary.writeMeta"));
        assertFalse(literal.contains("generateResult"));
        String shared=source("java/salve/core/reports/IsolatedReportWriter.java");
        assertTrue(shared.contains("IsolatedReportReceipt.DIRECTORY"));
        assertTrue(shared.contains("PrivateReportPdf.renderLiteral(directory,body,current)"));
        assertTrue(shared.contains("receipt.persist()"));
        assertTrue(shared.contains("IsolatedReportReceipt.restore(directory,file)"));
        assertTrue(shared.contains("IsolatedReportReceipt.marker(file)"));
        assertTrue(shared.contains("!current.getAsBoolean()"));
        assertFalse(shared.contains("ReportLibrary.writeMeta"));
        assertFalse(shared.contains("generateResult"));
        String pdf=source("java/salve/core/reports/PrivateReportPdf.java");
        assertTrue(pdf.contains("ReportTextLayout.literalLines"));
        assertTrue(pdf.contains("PdfRenderer"));
        assertTrue(pdf.contains("requireCurrent(current)"));
    }
    @Test public void privateRootHasBackupExclusionsAndReceiptGatedPreview()throws Exception {
        String files=source("res/xml/file_paths.xml");
        assertTrue(files.contains("pdf_datos"));
        assertTrue(files.contains("path=\"salve-isolated-reports/\""));
        assertTrue(source("res/xml/backup_rules.xml").contains("path=\"salve-isolated-reports/\""));
        String transfer=source("res/xml/data_extraction_rules.xml");
        assertEquals(2,transfer.split("salve-isolated-reports/",-1).length-1);
        String stage=source("java/salve/presentation/ui/SalveStageController.java");
        String preview=block(stage,"private void previewPdf(","private void sharePdf(");
        assertTrue(preview.contains("privateReportPdf(pdf.getAbsolutePath())"));
        assertTrue(preview.contains("isolatedPdfProof()!=proof"));
        assertTrue(preview.contains("closeIsolatedPdfPreview()"));
        assertTrue(stage.contains("MediaStore.MediaColumns.IS_PENDING"));
        String main=source("java/salve/presentation/ui/MainActivity.java");
        assertTrue(main.contains("stageController.closeIsolatedPdfPreview()"));
    }

    @Test public void latestOfficeWorkshopsRemainIndependentAndRequireTheirOwnGesture()throws Exception {
        String activity=source("java/salve/presentation/ui/MainActivity.java");
        assertTrue(activity.contains("setWordDraftListener"));
        assertTrue(activity.contains("setExcelDraftListener"));
        assertTrue(activity.contains("setHtmlDraftListener"));
        assertTrue(activity.contains("confirmExcelDraft(draft.id)"));
        assertTrue(activity.contains("confirmWordDraft(draft.id)"));
        assertTrue(activity.contains("String mensaje = inputChat.getText().toString();"));
        assertTrue(activity.contains("closeWordPreview();stageController.closeExcelPreview();stageController.closeIsolatedPdfPreview();"));
        String motor=source("java/salve/core/MotorConversacional.java");
        assertTrue(motor.contains("WordWorkshop.Route"));
        assertTrue(motor.contains("ExcelWorkshop.route("));
        assertTrue(motor.contains("HtmlPageDraft.brief"));
        String desk=source("java/salve/core/IsolatedReportDesk.java");
        String proposal=block(desk,"void propose(","void confirm(");
        assertFalse(proposal.contains("saveLiteralConfirmed"));
        assertFalse(proposal.contains("receipt.persist"));
        String files=source("res/xml/file_paths.xml");
        for(String root:new String[]{"html-workshop/","word-workshop/","excel-workshop/","salve-isolated-reports/"})
            assertTrue(root,files.contains(root));
    }
    @Test public void isolatedShareRequiresSameCurrentStampBeforeChooser()throws Exception {
        String stage=source("java/salve/presentation/ui/SalveStageController.java");
        String resolve=block(stage,"private java.io.File privateReportPdf(","void showPdfAttachment(");
        assertTrue(resolve.contains("SelfReport.verifiedSession"));
        assertTrue(resolve.contains("resolveIsolated("));
        assertTrue(resolve.contains("this::isolatedPdfProof"));
        String share=block(stage,"private void sharePdf(","private void savePdf(");
        int before=share.indexOf("final long proof=isolated?isolatedPdfProof()");
        int hash=share.indexOf("privateReportPdf(pdf.getAbsolutePath())");
        int recheck=share.lastIndexOf("if(isolated&&isolatedPdfProof()!=proof)return;");
        int chooser=share.indexOf("activity.startActivity(");
        assertTrue(before>=0&&before<hash&&hash<recheck&&recheck<chooser);
        assertTrue(share.contains(".provider\",verified)"));
        assertTrue(stage.contains("share.setOnClickListener(v -> sharePdf(pdf))"));
    }
    @Test public void actualIllustratedRouteUsesSelectedDrawingAndSameOwnerTicket()throws Exception {
        String stage=source("java/salve/presentation/ui/SalveStageController.java");
        String selection=block(stage,"private void openDrawingViewer(","private int sketchVersion");
        assertTrue(selection.contains("view.scene()"));
        assertTrue(selection.contains("final long reportProof=isolatedPdfProof()"));
        assertTrue(selection.contains("reportProof<=0?null"));
        assertTrue(selection.contains("isolatedPdfProof()!=reportProof"));
        assertTrue(selection.contains("illustratedReportUi.start(selected,reportProof)"));
        String viewer=source("java/salve/sketch/SketchViewerDialog.java");
        assertTrue(viewer.contains("if(reportAction!=null)"));
        assertTrue(viewer.contains("reportAction.run()"));
        String ui=source("java/salve/presentation/ui/IllustratedReportUi.java");
        assertTrue(ui.contains("gate.begin(dispatched)"));
        assertTrue(ui.contains("SketchReportImage.capture(selected,ticket)"));
        assertTrue(ui.contains("IllustratedReportDraft.fromSelectedDrawing"));
        assertTrue(ui.contains("draft.previewCopy(ticket)"));
        assertTrue(ui.contains("Guardar archivo local"));
        assertTrue(ui.contains("draft.saveConfirmed(activity.getApplicationContext(),ticket)"));
        assertTrue(ui.contains("receipt.matches"));
        assertTrue(ui.contains("ticket.getAsBoolean()"));
        assertTrue(ui.contains("onPause(LifecycleOwner owner)"));
        assertFalse(ui.contains("appendMessage("));
        assertFalse(ui.contains("generateResult"));
        assertFalse(ui.contains("VisualMemoryRepository"));
        String capture=source("java/salve/sketch/SketchReportImage.java");
        assertTrue(capture.contains("Sketches.animation(selected)"));
        assertTrue(capture.contains("animation.scene.cacheKey.equals(selected.cacheKey)"));
        assertTrue(capture.contains("ownerCurrent.getAsBoolean()"));
        assertFalse(capture.contains("Sketches.library("));
        assertFalse(capture.contains("BitmapFactory.decodeFile"));
        String draft=source("java/salve/core/reports/IllustratedReportDraft.java");
        assertTrue(draft.contains("consumed.compareAndSet(false,true)"));
        assertTrue(draft.contains("IsolatedReportWriter.save(context,body,this,ownerCurrent)"));
        String pdf=source("java/salve/core/reports/PrivateReportPdf.java");
        assertTrue(pdf.contains("page.render(proof,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)"));
    }
}
