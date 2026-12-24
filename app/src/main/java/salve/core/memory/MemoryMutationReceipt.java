package salve.core.memory;
import java.util.UUID;
import java.util.concurrent.*;
/** An expired wait is not a failed mutation. */
public final class MemoryMutationReceipt<T> {
 public enum Status { PENDING, CONFIRMED, FAILED }
 public static final class Result<T> {
  public final Status status; public final T value;
  Result(Status status,T value){this.status=status;this.value=value;}
 }
 private final String id=UUID.randomUUID().toString();
 private final Future<T> completion;
 public MemoryMutationReceipt(Future<T> completion){this.completion=java.util.Objects.requireNonNull(completion);}
 public String id(){return id;}
 public Result<T> await(long timeout,TimeUnit unit){
  try{return new Result<>(Status.CONFIRMED,completion.get(timeout,unit));}
  catch(TimeoutException pending){return new Result<>(Status.PENDING,null);}
  catch(InterruptedException interrupted){Thread.currentThread().interrupt();return new Result<>(Status.PENDING,null);}
  catch(ExecutionException | CancellationException failed){return new Result<>(Status.FAILED,null);}
 }
}
