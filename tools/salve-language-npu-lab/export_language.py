"""Export GRU step math statically; compare quantized recurrent language behavior in CPU reference."""
import pathlib,json,hashlib,time,statistics,math
import numpy as np
import torch
from torch import nn
import onnx
from onnx import helper,TensorProto,numpy_helper
import onnxruntime as ort
from onnxruntime.quantization import CalibrationDataReader,QuantType,quantize
from onnxruntime.quantization.execution_providers.qnn import get_qnn_qdq_config,qnn_preprocess_model
R=pathlib.Path(__file__).parent;O=pathlib.Path("build/salve-language-result")
man=json.loads((R/'corpus.json').read_text());train=json.loads((O/'train_report.json').read_text())
docs={(d['split'],d['lang'],d['id']):np.frombuffer((R/f"{d['id']}.txt").read_bytes(),dtype=np.uint8) for d in man}
def session(p):
 so=ort.SessionOptions();so.intra_op_num_threads=1;so.inter_op_num_threads=1
 return ort.InferenceSession(str(p),sess_options=so,providers=['CPUExecutionProvider'])
def export(name,h,l):
 with np.load(O/f'{name}.npz',allow_pickle=False) as f:w={k:f[k] for k in f.files}
 nodes=[];ini=[]
 def const(n,x):ini.append(numpy_helper.from_array(np.asarray(x,dtype=np.float32),n));return n
 def op(kind,ins,out):nodes.append(helper.make_node(kind,ins,[out],name=out));return out
 def linear(x,W,b,n):return op('Add',[op('MatMul',[x,const(n+'_W',W.T)],n+'_mm'),const(n+'_b',b)],n)
 vi=lambda n,sh:helper.make_tensor_value_info(n,TensorProto.FLOAT,sh)
 x=op('MatMul',['tok',const('E',w['emb__weight'])],'embed');states=[]
 for i in range(l):
  a=w[f'rnn__weight_ih_l{i}'];b=w[f'rnn__weight_hh_l{i}'];c=w[f'rnn__bias_ih_l{i}'];d=w[f'rnn__bias_hh_l{i}']
  hh=f'h{i}';chunks=[]
  for j,gate in enumerate(('r','z','n')):
   ix=slice(j*h,(j+1)*h);u=linear(x,a[ix],c[ix],f'l{i}_{gate}_x');v=linear(hh,b[ix],d[ix],f'l{i}_{gate}_h')
   if gate=='n':v=op('Mul',[chunks[0],v],f'l{i}_rn')
   v=op('Add',[u,v],f'l{i}_{gate}_sum');chunks.append(op('Tanh' if gate=='n' else 'Sigmoid',[v],f'l{i}_{gate}'))
  retention=op('Sub',[const(f'one{i}',np.ones((1,1),np.float32)),chunks[1]],f'l{i}_one_minus_z')
  x=op('Add',[op('Mul',[retention,chunks[2]],f'l{i}_new'),op('Mul',[chunks[1],hh],f'l{i}_old')],f'next{i}')
  states.append(x)
 logits=linear(x,w['out__weight'],w['out__bias'],'logits')
 g=helper.make_graph(nodes,'SalveByteGRUStep',[vi('tok',[1,256])]+[vi(f'h{i}',[1,h]) for i in range(l)],[vi('logits',[1,256])]+[vi(s,[1,h]) for s in states],initializer=ini)
 model=helper.make_model(g,producer_name="Salve laboratory",opset_imports=[helper.make_opsetid('',17)],ir_version=9);model=onnx.shape_inference.infer_shapes(model);onnx.checker.check_model(model);f=O/f'{name}_fp32.onnx';onnx.save(model,f);return f
def feed(b,state):return {'tok':np.eye(256,dtype=np.float32)[[int(b)]],**{f'h{i}':v for i,v in enumerate(state)}}
def init(h,l):return [np.zeros((1,h),np.float32) for i in range(l)]
def step(s,b,state):
 v=s.run(None,feed(b,state));return v[0].reshape(-1),v[1:]
def torch_parity(fp,name,h,l):
    class Ref(nn.Module):
        def __init__(self):
            super().__init__();self.emb=nn.Embedding(256,128);self.rnn=nn.GRU(128,h,l,batch_first=True);self.out=nn.Linear(h,256)
        def forward(self,x):
            z,st=self.rnn(self.emb(x));return self.out(z),st
    net=Ref()
    with np.load(O/f'{name}.npz',allow_pickle=False) as f:net.load_state_dict({k.replace('__','.'):torch.from_numpy(f[k]) for k in f.files})
    net.eval();s=session(fp);rng=np.random.default_rng(6791);mx=0.;correct=0;n=0
    for _ in range(4):
        seq=rng.integers(256,size=64);st=init(h,l)
        with torch.no_grad():pred,states=net(torch.tensor(seq)[None,:])
        for i,b in enumerate(seq):
            z,st=step(s,b,st);ref=pred[0,i].numpy();mx=max(mx,float(np.max(np.abs(z-ref))));correct+=int(z.argmax()==ref.argmax());n+=1
        for i in range(l):mx=max(mx,float(np.max(np.abs(st[i]-states[i].numpy()))))
    assert mx<1e-4,("Torch to ONNX parity error",mx)
    return {'n':n,'same_top1':correct,'max_abs_error':mx}
def calibration(fp,h,l):
 s=session(fp);samples=[];r=np.random.default_rng(8149)
 for lg in ('es','en'):
  seq=[v for (sp,g,_),v in docs.items() if sp=='train' and g==lg]
  for _ in range(6):
   d=seq[int(r.integers(len(seq)))];i=int(r.integers(len(d)-64));state=init(h,l)
   for b in d[i:i+64]:
    samples.append(feed(b,state));_,state=step(s,b,state)
 return samples
class Reader(CalibrationDataReader):
 def __init__(self,data):self.data=data;self.rewind()
 def get_next(self):return next(self.it,None)
 def rewind(self):self.it=iter(self.data)
def score(candidate,fp,h,l):
 a=session(candidate);base=session(fp);out={}
 for lg in ('es','en'):
  d=next(v for (sp,g,_),v in docs.items() if sp=='test' and g==lg);r=np.random.default_rng(3571+(lg=='en'))
  same=0;ok=0;n=0;loss=0.;mae=0.;timing=[]
  for _ in range(6):
   i=int(r.integers(len(d)-257));s=init(h,l);b=init(h,l)
   for t in range(256):
    tok=int(d[i+t]);target=int(d[i+t+1]);f=feed(tok,s);start=time.perf_counter();v=a.run(None,f);timing.append((time.perf_counter()-start)*1e6);z,s=v[0].reshape(-1),v[1:];bl,b=step(base,tok,b)
    if not np.all(np.isfinite(z)):raise ValueError('nonfinite logits')
    n+=1;same+=int(z.argmax()==bl.argmax());ok+=int(z.argmax()==target);mae+=float(np.mean(np.abs(z-bl)));mx=float(z.max());loss+=mx+math.log(float(np.exp(z-mx).sum()))-float(z[target])
  out[lg]={'n':n,'same_top1_fp32':same,'next_byte_correct':ok,'bits_per_byte':loss/n/math.log(2),'mean_logit_abs_error':mae/n,'median_cpu_call_us':statistics.median(timing)}
 return {'languages':out,'bytes':candidate.stat().st_size,'sha256':hashlib.sha256(candidate.read_bytes()).hexdigest()}
result={'note':'Static one-byte recurrent step; CPU only, not QNN physical evidence. Quantization calibration from train only; byte sequences from held-out authors.','models':{}}
for name,d in train['models'].items():
 h,l=d['h'],d['layers'];m=result['models'][name]={};fp=export(name,h,l);m['torch_parity']=torch_parity(fp,name,h,l);m['fp32']=score(fp,fp,h,l)
 pre=O/f'{name}_pre.onnx';changed=qnn_preprocess_model(str(fp),str(pre));src=str(pre if changed else fp);data=calibration(fp,h,l)
 for label,typ in [('u8',QuantType.QUInt8),('u16',QuantType.QUInt16)]:
  try:
   dst=O/f'{name}_{label}_qdq.onnx';quantize(src,str(dst),get_qnn_qdq_config(src,Reader(data),activation_type=typ,weight_type=QuantType.QUInt8));onnx.checker.check_model(onnx.load(dst));m[label]=score(dst,fp,h,l)
  except Exception as e:m[label]={'error':type(e).__name__+': '+str(e)}
 (O/'export_report.json').write_text(json.dumps(result,indent=2))
print(json.dumps(result,indent=2))
