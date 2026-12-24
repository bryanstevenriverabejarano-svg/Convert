package salve.work;
import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import salve.core.mind.CodeReviewStore;

/** Historical autonomous self-review jobs are inert. Existing reports remain available to the user. */
public final class CodeReviewWorker extends Worker {
    private static final String NAME="salve_code_review";
    public CodeReviewWorker(@NonNull Context context,@NonNull WorkerParameters params){super(context,params);}
    public static void enqueue(Context context){cancel(context);}
    public static void cancel(Context context){
        try{WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(NAME);}
        catch(RuntimeException ignored){/* doWork is inert */}
    }
    public static CodeReviewStore store(Context context){
        return new CodeReviewStore(new java.io.File(context.getApplicationContext().getFilesDir(),"self-code-review"));
    }
    @NonNull @Override public Result doWork(){return Result.success();}
}
