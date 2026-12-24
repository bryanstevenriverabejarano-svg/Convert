package salve.core.finance;

import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class PersonalBudgetStoreTest {
    @Test public void persistsAcrossInstancesAndRemovesPendingDataOnClear() throws Exception {
        File dir=Files.createTempDirectory("salve-budget").toFile();File file=new File(dir,"budget.json");
        try {
            PersonalBudgetStore store=new PersonalBudgetStore(file);
            assertNull(store.load().monthlyIncome);
            PersonalBudget budget=new PersonalBudget().withMonthlyIncome(new BigDecimal("1800"),"EUR")
                    .withExpense("Alquiler",new BigDecimal("650"),PersonalBudget.Category.NEED,"EUR");
            store.save(budget);
            assertEquals(budget.toJson(),new PersonalBudgetStore(file).load().toJson());
            Files.write(new File(dir,"budget.json.pending").toPath(),"incomplete update".getBytes(StandardCharsets.UTF_8));
            store.clear();assertFalse(file.exists());assertFalse(new File(dir,"budget.json.pending").exists());
            assertNull(store.load().monthlyIncome);
        } finally {for(File child:dir.listFiles())child.delete();dir.delete();}
    }
    @Test public void corruptFileIsRejectedAndPreserved() throws Exception {
        File file=File.createTempFile("salve-budget", ".json");
        try {
            Files.write(file.toPath(),"{broken".getBytes(StandardCharsets.UTF_8));
            assertThrows(java.io.IOException.class,()->new PersonalBudgetStore(file).load());
            assertEquals("{broken",new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));
            Files.write(file.toPath(),new byte[]{(byte)0xff});
            assertThrows(java.io.IOException.class,()->new PersonalBudgetStore(file).load());
        } finally {file.delete();}
    }
    @Test public void pendingUncommittedWriteDoesNotReplaceCurrentBudget() throws Exception {
        File dir=Files.createTempDirectory("salve-budget").toFile();File file=new File(dir,"budget.json");
        try {
            PersonalBudgetStore store=new PersonalBudgetStore(file);
            PersonalBudget original=new PersonalBudget().withMonthlyIncome(new BigDecimal("1000"),"EUR");store.save(original);
            Files.write(new File(dir,"budget.json.pending").toPath(),"{unfinished".getBytes(StandardCharsets.UTF_8));
            assertEquals(original.toJson(),store.load().toJson());
            PersonalBudget updated=original.withMonthlyIncome(new BigDecimal("1200"),"EUR");store.save(updated);
            assertEquals(updated.toJson(),store.load().toJson());assertFalse(new File(dir,"budget.json.pending").exists());
        } finally {for(File child:dir.listFiles())child.delete();dir.delete();}
    }
    @Test public void failedDestinationDoesNotCreateSuccessOrDestroyOtherFile() throws Exception {
        File file=File.createTempFile("salve-budget-parent", ".txt");
        try {Files.write(file.toPath(),"keep".getBytes(StandardCharsets.UTF_8));assertThrows(java.io.IOException.class,()->new PersonalBudgetStore(new File(file,"budget.json")).save(new PersonalBudget()));assertEquals("keep",new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));}
        finally {file.delete();}
    }

    @Test public void pendingSymbolicLinkNeverOverwritesAnotherLocalFile() throws Exception {
        File dir = Files.createTempDirectory("budget-fixture").toFile();
        File file = new File(dir,"budget.json"), victim = new File(dir,"other.txt");
        Files.write(victim.toPath(), "fixture sentinel".getBytes(StandardCharsets.UTF_8));
        try {
            Files.createSymbolicLink(new File(dir,"budget.json.pending").toPath(), victim.toPath());
            assertThrows(java.io.IOException.class, () -> new PersonalBudgetStore(file).save(new PersonalBudget()));
            assertEquals("fixture sentinel", new String(Files.readAllBytes(victim.toPath()), StandardCharsets.UTF_8));
            assertFalse(file.exists());
        } finally {for(File child:dir.listFiles())child.delete();dir.delete();}
    }

    @Test public void symbolicBudgetIsNotReadAsThePrivateLedger() throws Exception {
        File dir = Files.createTempDirectory("budget-fixture").toFile();
        File file = new File(dir,"budget.json"), other = new File(dir,"other.json");
        try {
            new PersonalBudgetStore(other).save(new PersonalBudget());
            Files.createSymbolicLink(file.toPath(), other.toPath());
            assertThrows(java.io.IOException.class, () -> new PersonalBudgetStore(file).load());
            assertTrue(other.exists());
        } finally {for(File child:dir.listFiles())child.delete();dir.delete();}
    }

    @Test public void failedPendingCleanupDoesNotRemovePrimaryLedger() throws Exception {
        File dir = Files.createTempDirectory("budget-fixture").toFile();
        File file = new File(dir,"budget.json"), pending = new File(dir,"budget.json.pending");
        try {
            PersonalBudgetStore store = new PersonalBudgetStore(file);
            store.save(new PersonalBudget());
            assertTrue(pending.mkdir());
            File blocked = new File(pending,"fixture.txt");
            Files.write(blocked.toPath(), new byte[]{1});
            assertThrows(java.io.IOException.class, store::clear);
            assertTrue(file.exists());
            blocked.delete();
        } finally {for(File child:dir.listFiles())child.delete();dir.delete();}
    }
}
