"""Static recurrent step designed for QNN/HTP operator subset.
Model weights are synthetic, trained on the user's lab CPU. No phone actions.
CPU parity is not NPU validation. Calibrate on actual reachable states.
"""
import pathlib,json,hashlib,time,statistics
import numpy as np
import onnx
from onnx import helper,TensorProto,numpy_helper
import onnxruntime as ort
from onnxruntime.quantization import CalibrationDataReader,QuantType,quantize
from onnxruntime.quantization.execution_providers.qnn import get_qnn_qdq_config,qnn_preprocess_model
R=pathlib.Path(__file__).parent
O=pathlib.Path("build/salve-npu-batch-result");O.mkdir(parents=True,exist_ok=True)
weights=R/"addressed_seed11.npz"
assert hashlib.sha256(weights.read_bytes()).hexdigest()=="0ed1491a3642be9606bdcb5671641ace194244f82d73bf9b65e2acf8325cc555"
with np.load(weights,allow_pickle=False) as f:p={k:f[k] for k in f.files}
D=8
def vi(name,shape):return helper.make_tensor_value_info(name,TensorProto.FLOAT,shape)
def node(op,ins,out):return helper.make_node(op,ins,[out],name=out)
nodes=[
node("MatMul",["value","E"],"embed"),node("Tanh",["embed"],"set_state"),
node("MatMul",["state","W"],"prod"),node("Add",["prod","b"],"inc_pre"),node("Tanh",["inc_pre"],"inc_state"),
node("Mul",["set_state","set_mask"],"s"),node("Mul",["inc_state","inc_mask"],"i"),
node("Mul",["state","keep_mask"],"k"),node("Add",["s","i"],"si"),node("Add",["si","k"],"next_state"),
node("MatMul",["next_state","O"],"read"),node("Add",["read","c"],"logits")]

# All rows are independent trajectories. No temporal dependencies are parallelized.
def make_model(batch):
    graph=helper.make_graph(nodes,"SalveFixedRecurrentBatch",[vi("state",[batch,8]),vi("value",[batch,4]),vi("set_mask",[batch,1]),vi("inc_mask",[batch,1]),vi("keep_mask",[batch,1])],[vi("next_state",[batch,8]),vi("logits",[batch,4])],initializer=[numpy_helper.from_array(v.astype(np.float32),k) for k,v in p.items()])
    model=helper.make_model(graph,producer_name="Salve laboratory",opset_imports=[helper.make_opsetid("",17)],ir_version=9)
    model=onnx.shape_inference.infer_shapes(model)
    onnx.checker.check_model(model)
    return model
def feed(h,op,v):
    a=np.eye(4,dtype=np.float32)[v]
    return {"state":h.astype(np.float32),"value":a,
            "set_mask":(op==0).astype(np.float32)[:,None],"inc_mask":(op==1).astype(np.float32)[:,None],"keep_mask":(op==2).astype(np.float32)[:,None]}
def exact(h,op,v):
    h=np.where((op==0)[:,None],np.tanh(p["E"][v]),np.where((op==1)[:,None],np.tanh(h@p["W"]+p["b"]),h))
    return h,h@p["O"]+p["c"]
class Reader(CalibrationDataReader):
    def __init__(self,b):
        r=np.random.default_rng(8149)
        h=np.zeros((b,8),np.float32);self.data=[]
        for t in range(240):
            op=np.zeros(b,dtype=np.int64) if t==0 else r.integers(3,size=b);v=r.integers(4,size=b)
            self.data.append(feed(h,op,v));h,_=exact(h,op,v)
        self.rewind()
    def get_next(self):return next(self.it,None)
    def rewind(self):self.it=iter(self.data)
def score(path,b):
    so=ort.SessionOptions();so.intra_op_num_threads=1;so.inter_op_num_threads=1
    s=ort.InferenceSession(str(path),sess_options=so,providers=["CPUExecutionProvider"])
    r=np.random.default_rng(731089);timing=[]; modes={};max_error=0.
    for mode in ("mixed","increment_only","carry_only"):
        v=r.integers(4,size=b);op=np.zeros(b,dtype=np.int64)
        h=np.zeros((b,8),np.float32);h,_=exact(h,op,v);candidate=s.run(None,feed(np.zeros_like(h),op,v))[0];gold=v.copy()
        ok=0;same=0;n=0
        for t in range(1000):
            op=r.integers(3,size=b) if mode=="mixed" else np.full(b,1 if mode=="increment_only" else 2,dtype=np.int64);v=r.integers(4,size=b)
            gold=np.where(op==0,v,np.where(op==1,(gold+1)%4,gold));h,bl=exact(h,op,v)
            f=feed(candidate,op,v);ts=time.perf_counter();candidate,l=s.run(None,f);timing.append((time.perf_counter()-ts)*1e6)
            max_error=max(max_error,float(np.max(np.abs(candidate-h))))
            n+=b;ok+=int(np.sum(l.argmax(1)==gold));same+=int(np.sum(l.argmax(1)==bl.argmax(1)))
        modes[mode]={"n":n,"correct_gold":ok,"same_fp32":same}
    return {"modes":modes,"gold":sum(m["correct_gold"] for m in modes.values()),"n":sum(m["n"] for m in modes.values()),"max_state_error":max_error,"median_cpu_call_us":statistics.median(timing),"median_cpu_us_per_row":statistics.median(timing)/b,"bytes":path.stat().st_size,"sha256":hashlib.sha256(path.read_bytes()).hexdigest()}
result={"note":"CPU reference only, independent lanes; physical HTP performance still needs device test.","batches":{}}
for b in (1,8,32,128):
    out=result["batches"][str(b)]={}
    fp=O/f"batch{b}_fp32.onnx";onnx.save(make_model(b),fp);out["fp32"]=score(fp,b)
    pre=O/f"batch{b}_pre.onnx";changed=qnn_preprocess_model(str(fp),str(pre));src=str(pre if changed else fp)
    for name,tp in [("u8",QuantType.QUInt8),("u16",QuantType.QUInt16)]:
        try:
            target=O/f"batch{b}_{name}_qdq.onnx"
            quantize(src,str(target),get_qnn_qdq_config(src,Reader(b),activation_type=tp,weight_type=QuantType.QUInt8))
            onnx.checker.check_model(onnx.load(target));out[name]=score(target,b)
        except Exception as e:out[name]={"error":type(e).__name__+": "+str(e)}
    (O/"result.json").write_text(json.dumps(result,indent=2))
    assert out["fp32"]["n"]==out["fp32"]["gold"]
print(json.dumps(result,indent=2))
