package salve.core.memory;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class MemoryMutationReceiptTest {
 @Test public void delayedCommitAndCleanupRemainPendingAndThenConfirmExactlyOnce() throws Exception {
  CountDownLatch release = new CountDownLatch(1);
  AtomicInteger commits=new AtomicInteger(), cleanups=new AtomicInteger();
  try (OrderedMemoryWrites writes=new OrderedMemoryWrites()) {
   MemoryMutationReceipt<Boolean> operation=new MemoryMutationReceipt<>(writes.submit(()-> {
    release.await(); commits.incrementAndGet(); cleanups.incrementAndGet(); return true;
   }));
   assertEquals(MemoryMutationReceipt.Status.PENDING,operation.await(1,TimeUnit.MILLISECONDS).status);
   assertEquals(0,commits.get()); assertEquals(0,cleanups.get());
   release.countDown();
   assertEquals(MemoryMutationReceipt.Status.CONFIRMED,operation.await(2,TimeUnit.SECONDS).status);
   assertTrue(operation.await(0,TimeUnit.MILLISECONDS).value);
   assertEquals(1,commits.get());assertEquals(1,cleanups.get());
   writes.awaitReady(2,TimeUnit.SECONDS);
  } finally {release.countDown();}
 }
 @Test public void transactionRejectedBeforeMutationDoesNotPoisonOtherOperations() throws Exception {
  try(OrderedMemoryWrites writes=new OrderedMemoryWrites()) {
   MemoryMutationReceipt<Boolean> canceled=new MemoryMutationReceipt<>(writes.submit(()-> {
    throw new OrderedMemoryWrites.MutationRejected("revoked");
   }));
   assertEquals(MemoryMutationReceipt.Status.FAILED,canceled.await(2,TimeUnit.SECONDS).status);
   writes.awaitReady(2,TimeUnit.SECONDS);
  }
 }
 @Test public void failedCommitCannotLookLikeSuccessfulDeletion() {
  try (OrderedMemoryWrites writes=new OrderedMemoryWrites()) {
   MemoryMutationReceipt<Boolean> operation=new MemoryMutationReceipt<>(writes.submit(()-> {
    throw new IllegalStateException("I/O synthetic");
   }));
   assertEquals(MemoryMutationReceipt.Status.FAILED,operation.await(2,TimeUnit.SECONDS).status);
   assertNull(operation.await(0,TimeUnit.MILLISECONDS).value);
  }
 }
}
