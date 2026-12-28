package salve.core.voice;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import java.nio.LongBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Official Silero VAD v6.2.3 ONNX interface: 64 past samples + 512 at 16 kHz, recurrent state
 * [2,1,128]. CPU-only isolated session per candidate phrase, no persisted PCM or state. */
public final class SileroOnnxVad implements SpeechPresenceGate.Scorer {
    public static final String ASSET="speech-presence/silero_vad_v6_2_3.onnx";
    public static final int MODEL_BYTES=2327524;
    public static final String MODEL_SHA="1a153a22f4509e292a94e67d6f9b85e8deb25b4988682b7e174c65279d8788e3";
    private final OrtEnvironment environment;
    private final OrtSession session;
    private final OnnxTensor sampleRate;
    private final float[][] input=new float[1][576];
    private final float[] context=new float[64];
    private float[][][] state=new float[2][1][128];
    private boolean closed;
    public static SileroOnnxVad open(byte[] model)throws Exception {
        if(model==null || model.length!=MODEL_BYTES)throw new IllegalArgumentException("VAD model length");
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(model);
        byte[] expected=new byte[32];for(int i=0;i<32;i++)expected[i]=(byte)Integer.parseInt(MODEL_SHA.substring(i*2,i*2+2),16);
        if(!MessageDigest.isEqual(digest,expected))throw new IllegalArgumentException("VAD model SHA-256");
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        OrtSession modelSession;
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(1);options.setInterOpNumThreads(1);
            options.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            // No NNAPI/OpenCL provider: use the existing ONNX Runtime CPU provider only.
            modelSession=env.createSession(model,options);
        }
        try{return new SileroOnnxVad(env,modelSession);}
        catch(Exception|LinkageError|OutOfMemoryError bad){modelSession.close();throw bad;}
    }
    private SileroOnnxVad(OrtEnvironment env,OrtSession session)throws Exception{
        this.environment=env;this.session=session;
        if(!session.getInputNames().equals(new java.util.HashSet<>(Arrays.asList("input","state","sr")))
                || !session.getOutputNames().equals(new java.util.HashSet<>(Arrays.asList("output","stateN"))))
            throw new IllegalArgumentException("VAD model signature");
        // sr is scalar int64 in the pinned graph.
        sampleRate=OnnxTensor.createTensor(env,LongBuffer.wrap(new long[]{16000}),new long[0]);
    }
    @Override public float score(float[] frame)throws Exception{
        if(closed || frame.length!=512)throw new IllegalStateException("VAD frame");
        System.arraycopy(context,0,input[0],0,64);
        System.arraycopy(frame,0,input[0],64,512);
        try(OnnxTensor audio=OnnxTensor.createTensor(environment,input);
            OnnxTensor recurrent=OnnxTensor.createTensor(environment,state)){
            Map<String,OnnxTensor> values=new HashMap<>();
            values.put("input",audio);values.put("state",recurrent);values.put("sr",sampleRate);
            try(OrtSession.Result result=session.run(values)){
                float[][] output=(float[][])result.get("output").get().getValue();
                float[][][] next=(float[][][])result.get("stateN").get().getValue();
                if(output.length!=1 || output[0].length!=1 || next.length!=2 || next[0].length!=1 || next[1].length!=1
                        || next[0][0].length!=128 || next[1][0].length!=128)throw new IllegalStateException("VAD output shape");
                wipeState(state);state=next;
                System.arraycopy(frame,448,context,0,64);
                return output[0][0];
            }
        }finally{Arrays.fill(input[0],0f);}
    }
    private static void wipeState(float[][][] values){for(float[][] a:values)for(float[] b:a)Arrays.fill(b,0f);}
    @Override public void close()throws Exception{
        if(closed)return;closed=true;Arrays.fill(context,0f);Arrays.fill(input[0],0f);wipeState(state);
        try{sampleRate.close();}finally{session.close();}
    }
}