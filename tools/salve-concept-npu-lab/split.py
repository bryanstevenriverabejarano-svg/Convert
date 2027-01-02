"""Experimental mixed host/NPU plan: keep recurrent state updates FP32 on host.
Two statically shaped neural subgraphs are quantized independently. This is only
CPU numerical validation; no claim that either graph runs on physical HTP."""
import pathlib,json,hashlib,time,statistics
import numpy as np
import onnx
from onnx import helper,TensorProto,numpy_helper
import onnxruntime as ort
from onnxruntime.quantization import CalibrationDataReader,QuantType,quantize
from onnxruntime.quantization.execution_providers.qnn import get_qnn_qdq_config,qnn_preprocess_model
R=pathlib.Path(__file__).parent; O=pathlib.Path("build/concept-split-result");O.mkdir(parents=True,exist_ok=True)
w=R/"weights.json";assert hashlib.sha256(w.read_bytes()).hexdigest()=="f4058ced044143105b7a782f0d9be0f7044d326c496076e72b61b58551829a04"
p={k:np.asarray(v,np.float32) for k,v in json.loads(w.read_text())["params"].items()};ds=json.loads((R/"tensors.json").read_text())
def sig(x):return 1/(1+np.exp(-x))
def neural1(d):
 x,a,z,y=(d[k] for k in ("X","A","Z","Y"));u=np.concatenate([x,z,a@z,np.broadcast_to(z.mean(0),(6,8)),np.broadcast_to(y,(6,4))],1)
 h=np.tanh(u@p["W1"]+p["b1"]);return sig(h@p["Wg"]+p["bg"]),np.tanh(h@p["W2"]+p["b2"])
def hostz(z,g,dz,m):return ((1-g)*z+g*dz)*m
def neural2(d):
 zn,m,y=(d[k] for k in ("Zn","mask","Y"))
 att=m*sig(zn@p["Wp"]+p["bp"]);hy=np.tanh(np.concatenate([att.T@zn,zn.mean(0,keepdims=True),y],1)@p["Wy1"]+p["by1"])
 return hy@p["Wy2"]+p["by2"]
def m1(row,z,y):return {"X":np.array(row["X"],np.float32),"A":np.array(row["A"],np.float32),"Z":z,"Y":y}
def m2(zn,m,y):return {"Zn":zn,"mask":m,"Y":y}
def ref(row,z,y):
 mask=np.array(row["mask"],np.float32).reshape(6,1)
 g,dz=neural1(m1(row,z,y));zn=hostz(z,g,dz,mask);yn=y+neural2(m2(zn,mask,y))
 return zn,yn
def build(which):
 N=[];constants={}
 def vi(n,s):return helper.make_tensor_value_info(n,TensorProto.FLOAT,s)
 def op(t,ins,o,**kw):N.append(helper.make_node(t,ins,[o],name=o,**kw));return o
 def mm(x,w,o):return op("MatMul",[x,w],o)
 def add(x,b,o):return op("Add",[x,b],o)
 def dense(x,W,b,o,act=None):
  constants[W]=p[W];constants[b]=p[b]
  v=add(mm(x,W,o+"_m"),b,o+"_pre" if act else o)
  return op(act,[v],o) if act else v
 if which==1:
  constants.update(mean6=np.full((6,6),1/6,np.float32),ones6=np.ones((6,1),np.float32))
  u=op("Concat",["X","Z",mm("A","Z","peer"),mm("mean6","Z","mean"),mm("ones6","Y","yb")],"U",axis=1)
  h=dense(u,"W1","b1","H","Tanh")
  dense(h,"Wg","bg","G","Sigmoid");dense(h,"W2","b2","DZ","Tanh")
  inputs=[vi("X",[6,12]),vi("A",[6,6]),vi("Z",[6,8]),vi("Y",[1,4])];outs=[vi("G",[6,8]),vi("DZ",[6,8])]
 else:
  constants["mean1"]=np.full((1,6),1/6,np.float32)
  att=op("Mul",[dense("Zn","Wp","bp","att0","Sigmoid"),"mask"],"att")
  at=op("Transpose",[att],"attT",perm=[1,0])
  yin=op("Concat",[mm(at,"Zn","pooled"),mm("mean1","Zn","mean"),"Y"],"yin",axis=1)
  hy=dense(yin,"Wy1","by1","HY","Tanh");dense(hy,"Wy2","by2","DY")
  inputs=[vi("Zn",[6,8]),vi("mask",[6,1]),vi("Y",[1,4])];outs=[vi("DY",[1,4])]
 g=helper.make_graph(N,f"SalveSplit{which}",inputs,outs,initializer=[numpy_helper.from_array(a,k) for k,a in constants.items()])
 model=helper.make_model(g,opset_imports=[helper.make_opsetid("",17)],ir_version=9);model=onnx.shape_inference.infer_shapes(model);onnx.checker.check_model(model)
 path=O/f"block{which}_fp32.onnx";onnx.save(model,path);return path
samples={1:[],2:[]}
for row in ds["train"]:
 z=np.zeros((6,8),np.float32);y=np.zeros((1,4),np.float32);mask=np.array(row["mask"],np.float32).reshape(6,1)
 for _ in range(6):
  a=m1(row,z,y);samples[1].append(a);g,dz=neural1(a);z=hostz(z,g,dz,mask)
  b=m2(z,mask,y);samples[2].append(b);y=y+neural2(b)
class Reader(CalibrationDataReader):
 def __init__(self,k):self.data=samples[k];self.rewind()
 def rewind(self):self.it=iter(self.data)
 def get_next(self):return next(self.it,None)
paths={i:build(i) for i in (1,2)}
def ses(path):
 so=ort.SessionOptions();so.intra_op_num_threads=1;so.inter_op_num_threads=1
 return ort.InferenceSession(str(path),sess_options=so,providers=["CPUExecutionProvider"])
def score(p1,p2):
 s1,s2=ses(p1),ses(p2);out={str(k):{"gold":0,"same_ref":0,"false_confirm":0,"max_state_error":0.,"max_logits_error":0.} for k in (1,3,6)};lat=[]
 for row in ds["holdout"]:
  z=np.zeros((6,8),np.float32);y=np.zeros((1,4),np.float32);rz=z.copy();ry=y.copy();mask=np.array(row["mask"],np.float32).reshape(6,1)
  for k in range(1,7):
   rz,ry=ref(row,rz,ry);ts=time.perf_counter();g,dz=s1.run(None,m1(row,z,y));z=hostz(z,g,dz,mask);dy=s2.run(None,m2(z,mask,y))[0];y=y+dy;lat.append((time.perf_counter()-ts)*1e6)
   if k in (1,3,6):
    d=out[str(k)];pred=int(y.argmax());gold=row["gold_index"]
    d["gold"]+=int(pred==gold);d["same_ref"]+=int(pred==int(ry.argmax()));d["false_confirm"]+=int(pred in (0,1) and gold in (2,3));d["max_state_error"]=max(d["max_state_error"],float(np.abs(rz-z).max()));d["max_logits_error"]=max(d["max_logits_error"],float(np.abs(ry-y).max()))
 return {"results":out,"median_cpu_step_us":statistics.median(lat),"bytes":p1.stat().st_size+p2.stat().st_size,"sha256":[hashlib.sha256(x.read_bytes()).hexdigest() for x in (p1,p2)]}
result={"note":"CPU only; two graph submissions per iteration; pure host FP32 residual state. Compare to unsplit experiment.","fp32":score(paths[1],paths[2])}
(O/"result.json").write_text(json.dumps(result,indent=2))
for label,tp in [("u8",QuantType.QUInt8),("u16",QuantType.QUInt16)]:
 try:
  pp={}
  for k in (1,2):
   src=paths[k];pre=O/f"block{k}_pre.onnx"
   if qnn_preprocess_model(str(src),str(pre)):src=pre
   dst=O/f"block{k}_{label}.onnx";q=get_qnn_qdq_config(str(src),Reader(k),activation_type=tp,weight_type=QuantType.QUInt8);quantize(str(src),str(dst),q);onnx.checker.check_model(onnx.load(dst));pp[k]=dst
  result[label]=score(pp[1],pp[2])
 except Exception as e:result[label]={"error":type(e).__name__+": "+str(e)}
 (O/"result.json").write_text(json.dumps(result,indent=2))
print(json.dumps(result,indent=2))
assert all(x["same_ref"]==120 for x in result["fp32"]["results"].values())

