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
O=pathlib.Path("build/salve-npu-result");O.mkdir(parents=True,exist_ok=True)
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
graph=helper.make_graph(nodes,"SalveFixedRecurrentStep",[vi("state",[1,8]),vi("value",[1,4]),vi("set_mask",[1,1]),vi("inc_mask",[1,1]),vi("keep_mask",[1,1])],[vi("next_state",[1,8]),vi("logits",[1,4])],initializer=[numpy_helper.from_array(v.astype(np.float32),k) for k,v in p.items()])
model=helper.make_model(graph,producer_name="Salve laboratory",opset_imports=[helper.make_opsetid("",17)],ir_version=9)
model=onnx.shape_inference.infer_shapes(model)
onnx.checker.check_model(model)
fp=O/"salve_step_fp32.onnx";onnx.save(model,fp)
def feed(h,op,v):
    a=np.zeros((1,4),np.float32);a[0,v]=1
    return {"state":h.astype(np.float32).reshape(1,8),"value":a,
            "set_mask":np.array([[op==0]],np.float32),"inc_mask":np.array([[op==1]],np.float32),"keep_mask":np.array([[op==2]],np.float32)}
def exact(h,op,v):
    if op==0:h=np.tanh(p["E"][v])
    if op==1:h=np.tanh(h@p["W"]+p["b"])
    return h,h@p["O"]+p["c"]
def calibration():
    r=np.random.default_rng(8149); data=[]
    for _ in range(20):
        h=np.zeros(8,np.float32)
        for t in range(40):
            op=0 if t==0 else int(r.integers(3));v=int(r.integers(4));data.append(feed(h,op,v));h,_=exact(h,op,v)
    return data
class Reader(CalibrationDataReader):
    def __init__(self):self.data=calibration();self.rewind()
    def get_next(self):return next(self.it,None)
    def rewind(self):self.it=iter(self.data)
def session(path):
    so=ort.SessionOptions();so.intra_op_num_threads=1;so.inter_op_num_threads=1
    return ort.InferenceSession(str(path),sess_options=so,providers=["CPUExecutionProvider"])
def score(path):
    s=session(path);r=np.random.default_rng(731089);n=0;ok=0;gold_ok=0;max_state=0.;max_logits=0.;timing=[]
    # Distinct trajectories: random 32-slot operations, pure increment sequence with no refresh,
    # prolonged no-op held state. Independently computed integer gold, model never sees it.
    per={}
    for mode in ("mixed","increment_only","carry_only"):
        mode_n=mode_ok=mode_gold=0
        for history in range(5):
            nslots=32 if mode=="mixed" else 1
            base=np.zeros((nslots,8),np.float32);candidate=base.copy();gold=np.zeros(nslots,np.int64)
            for i in range(nslots):
                v=int(r.integers(4));base[i],_=exact(base[i],0,v);candidate[i]=s.run(None,feed(candidate[i],0,v))[0].reshape(-1);gold[i]=v
            for t in range(1000):
                idx=int(r.integers(nslots));op=int(r.integers(3)) if mode=="mixed" else 1 if mode=="increment_only" else 2; v=int(r.integers(4))
                base[idx],bl=exact(base[idx],op,v)
                if op==0:gold[idx]=v
                if op==1:gold[idx]=(gold[idx]+1)%4
                ts=time.perf_counter();h,l=s.run(None,feed(candidate[idx],op,v));timing.append((time.perf_counter()-ts)*1e6)
                candidate[idx]=h.reshape(-1);l=l.reshape(-1)
                max_state=max(max_state,float(np.max(np.abs(base[idx]-candidate[idx]))))
                max_logits=max(max_logits,float(np.max(np.abs(l-bl))))
                same=int(l.argmax()==bl.argmax());correct=int(l.argmax()==gold[idx]);ok+=same;gold_ok+=correct;n+=1;mode_n+=1;mode_ok+=same;mode_gold+=correct
        per[mode]={"n":mode_n,"same_fp32":mode_ok,"correct_gold":mode_gold}
    return {"n":n,"same_fp32":ok,"correct_gold":gold_ok,"max_state_abs_error":max_state,"max_logits_abs_error":max_logits,"median_cpu_step_us":statistics.median(timing),"modes":per,"bytes":path.stat().st_size,"sha256":hashlib.sha256(path.read_bytes()).hexdigest()}
result={"weight_sha256":hashlib.sha256(weights.read_bytes()).hexdigest(),"providers":ort.get_available_providers(),"ort_version":ort.__version__,"onnx_version":onnx.__version__,"ops":sorted(set(n.op_type for n in model.graph.node)),"static_shapes":True,"note":"CPU only; no HTP execution proven. QDQ calibration uses actual reachable synthetic states.","fp32":score(fp)}
(O/"result.json").write_text(json.dumps(result,indent=2))
pre=O/"preprocess.onnx"
changed=qnn_preprocess_model(str(fp),str(pre))
source=str(pre if changed else fp)
for name,tp in [("u8",QuantType.QUInt8),("u16",QuantType.QUInt16)]:
    try:
        target=O/f"salve_step_{name}_qdq.onnx"
        config=get_qnn_qdq_config(source,Reader(),activation_type=tp,weight_type=QuantType.QUInt8)
        quantize(source,str(target),config)
        onnx.checker.check_model(onnx.load(target))
        result[name]=score(target)
    except Exception as e:result[name]={"error":type(e).__name__+": "+str(e)}
    (O/"result.json").write_text(json.dumps(result,indent=2))
print(json.dumps(result,indent=2))
assert result["fp32"]["same_fp32"]==result["fp32"]["n"] and result["fp32"]["correct_gold"]==result["fp32"]["n"]

