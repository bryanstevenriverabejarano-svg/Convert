"""Static recurrent step for downloaded, verified 913-parameter concept lab.
Independent NumPy reference and QDQ CPU numerical parity, not physical NPU proof.
All shapes fixed; loop and evidence verification remain in host.
"""
import json,pathlib,hashlib,time,statistics
import numpy as np
import onnx
from onnx import helper,TensorProto,numpy_helper
import onnxruntime as ort
from onnxruntime.quantization import CalibrationDataReader,QuantType,quantize
from onnxruntime.quantization.execution_providers.qnn import get_qnn_qdq_config,qnn_preprocess_model
R=pathlib.Path(__file__).parent; O=pathlib.Path("build/concept-npu-result");O.mkdir(parents=True,exist_ok=True)
w=R/"weights.json";assert hashlib.sha256(w.read_bytes()).hexdigest()=="f4058ced044143105b7a782f0d9be0f7044d326c496076e72b61b58551829a04"
p={k:np.asarray(v,np.float32) for k,v in json.loads(w.read_text())["params"].items()};assert sum(a.size for a in p.values())==913
ds=json.loads((R/"tensors.json").read_text()); assert len(ds["train"])==160 and len(ds["holdout"])==120
def feed(row,z,y):
    return {"X":np.array(row["X"],np.float32),"A":np.array(row["A"],np.float32),"mask":np.array(row["mask"],np.float32).reshape(6,1),"Z":z,"Y":y}
def sig(x):return 1/(1+np.exp(-x))
def ref(d):
    x,a,m,z,y=(d[k] for k in ("X","A","mask","Z","Y"))
    peer=a@z;mean=np.broadcast_to(z.mean(0),(6,8));yb=np.broadcast_to(y,(6,4))
    h=np.tanh(np.concatenate([x,z,peer,mean,yb],axis=1)@p["W1"]+p["b1"])
    g=sig(h@p["Wg"]+p["bg"]);dz=np.tanh(h@p["W2"]+p["b2"])
    zn=((1-g)*z+g*dz)*m
    att=m*sig(zn@p["Wp"]+p["bp"])
    pooled=att.T@zn; zm=zn.mean(0,keepdims=True)
    hy=np.tanh(np.concatenate([pooled,zm,y],axis=1)@p["Wy1"]+p["by1"])
    yn=y+hy@p["Wy2"]+p["by2"]
    return zn,yn
def vi(n,s):return helper.make_tensor_value_info(n,TensorProto.FLOAT,s)
N=[]
def op(t,ins,o,**kw):N.append(helper.make_node(t,ins,[o],name=o,**kw));return o
def mm(x,w,o):return op("MatMul",[x,w],o)
def add(x,b,o):return op("Add",[x,b],o)
def dense(x,W,b,o,act=None):
    v=add(mm(x,W,o+"_m"),b,o+"_pre" if act else o)
    return op(act,[v],o) if act else v
peer=mm("A","Z","peer");mean=mm("mean6","Z","mean");yb=mm("ones6","Y","yb")
u=op("Concat",["X","Z",peer,mean,yb],"U",axis=1);h=dense(u,"W1","b1","H","Tanh")
g=dense(h,"Wg","bg","G","Sigmoid");dz=dense(h,"W2","b2","DZ","Tanh")
minus=op("Sub",["one",g],"invG");old=op("Mul",[minus,"Z"],"old");new=op("Mul",[g,dz],"new")
zn=op("Mul",[add(old,new,"Zraw"),"mask"],"Znext")
att=op("Mul",[dense(zn,"Wp","bp","att0","Sigmoid"),"mask"],"att")
att_t=op("Transpose",[att],"attT",perm=[1,0]);pooled=mm(att_t,zn,"pooled")
zm=mm("mean1",zn,"zm");yin=op("Concat",[pooled,zm,"Y"],"yin",axis=1);hy=dense(yin,"Wy1","by1","HY","Tanh")
yn=add("Y",dense(hy,"Wy2","by2","dy"),"Ynext")
init={**p,"mean6":np.full((6,6),1/6,np.float32),"mean1":np.full((1,6),1/6,np.float32),"ones6":np.ones((6,1),np.float32),"one":np.array([1.],np.float32)}
graph=helper.make_graph(N,"SalveConceptStaticStep",[vi("X",[6,12]),vi("A",[6,6]),vi("mask",[6,1]),vi("Z",[6,8]),vi("Y",[1,4])],[vi("Znext",[6,8]),vi("Ynext",[1,4])],initializer=[numpy_helper.from_array(a,k) for k,a in init.items()])
model=helper.make_model(graph,producer_name="Salve laboratory independent export",opset_imports=[helper.make_opsetid("",17)],ir_version=9);model=onnx.shape_inference.infer_shapes(model);onnx.checker.check_model(model)
fp=O/"salve_concept_step_fp32.onnx";onnx.save(model,fp)
class Reader(CalibrationDataReader):
    def __init__(self):
        self.data=[]
        for row in ds["train"]:
            z=np.zeros((6,8),np.float32);y=np.zeros((1,4),np.float32)
            for k in range(6):
                d=feed(row,z,y);self.data.append(d);z,y=ref(d)
        self.rewind()
    def rewind(self):self.it=iter(self.data)
    def get_next(self):return next(self.it,None)
def evaluate(path):
    so=ort.SessionOptions();so.intra_op_num_threads=1;so.inter_op_num_threads=1
    s=ort.InferenceSession(str(path),sess_options=so,providers=["CPUExecutionProvider"])
    out={str(k):{"gold":0,"ref_gold":0,"same_ref":0,"false_confirm":0,"max_state_error":0.,"max_logits_error":0.} for k in (1,3,6)}
    lat=[]
    for row in ds["holdout"]:
        z=np.zeros((6,8),np.float32);y=np.zeros((1,4),np.float32);rz=z.copy();ry=y.copy()
        for k in range(1,7):
            rz,ry=ref(feed(row,rz,ry));d=feed(row,z,y)
            ts=time.perf_counter();z,y=s.run(None,d);lat.append((time.perf_counter()-ts)*1e6)
            if k not in (1,3,6):continue
            r=out[str(k)];pred=int(y.argmax());rp=int(ry.argmax());gold=row["gold_index"]
            r["gold"]+=int(pred==gold);r["ref_gold"]+=int(rp==gold);r["same_ref"]+=int(pred==rp);r["false_confirm"]+=int(pred in (0,1) and gold in (2,3))
            r["max_state_error"]=max(r["max_state_error"],float(np.abs(rz-z).max()));r["max_logits_error"]=max(r["max_logits_error"],float(np.abs(ry-y).max()))
    return {"holdout":120,"results":out,"median_cpu_step_us":statistics.median(lat),"bytes":path.stat().st_size,"sha256":hashlib.sha256(path.read_bytes()).hexdigest()}
result={"weight_sha256":hashlib.sha256(w.read_bytes()).hexdigest(),"fixture_sha256":hashlib.sha256((R/"tensors.json").read_bytes()).hexdigest(),"ops":sorted(set(n.op_type for n in model.graph.node)),"train_calibration":960,"providers":ort.get_available_providers(),"note":"Only CPU parity. No NPU support or general conversational capability proven.","fp32":evaluate(fp)}
(O/"result.json").write_text(json.dumps(result,indent=2))
pre=O/"preprocess.onnx";changed=qnn_preprocess_model(str(fp),str(pre));src=str(pre if changed else fp)
for name,tp in [("u8",QuantType.QUInt8),("u16",QuantType.QUInt16)]:
    try:
        dst=O/f"salve_concept_step_{name}_qdq.onnx"
        config=get_qnn_qdq_config(src,Reader(),activation_type=tp,weight_type=QuantType.QUInt8)
        quantize(src,str(dst),config);onnx.checker.check_model(onnx.load(dst));result[name]=evaluate(dst)
    except Exception as e:result[name]={"error":type(e).__name__+": "+str(e)}
    (O/"result.json").write_text(json.dumps(result,indent=2))
print(json.dumps(result,indent=2))
assert all(x["same_ref"]==120 for x in result["fp32"]["results"].values())

