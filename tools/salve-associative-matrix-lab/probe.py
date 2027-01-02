"""Synthetic spatial vision encoder for Salve: object facts, not real camera or general vision.
Compare factorized object attributes vs joint color-shape classification on same scenes.
No user images or microphone. Static 64x64 conv graph can later be exported to Hexagon.
"""
import pathlib,json,math,random,time,collections
import numpy as np
import torch
from torch import nn
import torch.nn.functional as F
O=pathlib.Path("build/salve-matrix-probe");O.mkdir(parents=True,exist_ok=True)
torch.set_num_threads(2);torch.set_num_interop_threads(1)
SIZE=64;GRID=4;C=6;S=3
COL=np.array([[.9,.13,.12],[.15,.85,.18],[.12,.24,.92],[.9,.85,.13],[.1,.85,.88],[.86,.12,.87]],np.float32)
Y,X=np.mgrid[0:SIZE,0:SIZE]
# Random holdout shape per color, all individual colors and shapes in train.
HOLDOUT=[0,2,1,1,0,2]
def draw(r,split):
 n=5 if split=='crowded' else 4 if split=='fresh' else int(r.integers(2,4));cells=r.choice(16,n,replace=False);colors=r.choice(C,n,replace=False)
 # Independent background and illumination; OOD contrast/noise deliberately stronger.
 bg=r.uniform(.03,.25,size=(3,1,1)).astype(np.float32);gx=r.uniform(-.08,.08,(3,1,1)).astype(np.float32)*(X/SIZE-.5);gy=r.uniform(-.08,.08,(3,1,1)).astype(np.float32)*(Y/SIZE-.5)
 image=np.broadcast_to(bg+gx+gy,(3,SIZE,SIZE)).copy();labels=np.full((GRID,GRID,3),-1,np.int64);centers=np.zeros((GRID,GRID,2),np.float32)
 objects=[]
 for cell,c in zip(cells,colors):
  row,col=divmod(int(cell),GRID);cx=col*16+r.uniform(5.5,10.5);cy=row*16+r.uniform(5.5,10.5);rad=r.uniform(3.2,6.2) if split not in ('contrast','fresh') else r.uniform(3.0,7.2)
  shape=HOLDOUT[c] if split in ('novel_pairs','fresh') else int(r.choice([s for s in range(S) if s!=HOLDOUT[c]]))
  dx=X-cx;dy=Y-cy
  if shape==0:mask=dx*dx+dy*dy<=rad*rad
  elif shape==1:
   ang=r.uniform(-.75,.75) if split=='fresh' else r.uniform(-.45,.45);u=dx*np.cos(ang)-dy*np.sin(ang);v=dx*np.sin(ang)+dy*np.cos(ang);mask=(np.abs(u)<=rad*.88)&(np.abs(v)<=rad*.88)
  else:
   a=r.uniform(-.65,.65) if split=='fresh' else r.uniform(-.35,.35);u=dx*np.cos(a)-dy*np.sin(a);v=dx*np.sin(a)+dy*np.cos(a);mask=(v>=-rad)&(v<=rad)&(np.abs(u)<=(v+rad)/2)
  co=np.clip(COL[c]*r.uniform(.7,1.05)+r.uniform(-.08,.08,3),0,1).astype(np.float32)
  if split in ('contrast','fresh'):co=np.clip(co*r.uniform(.5,.8)+bg[:,0,0]*.15,0,1)
  image[:,mask]=co[:,None];labels[row,col]=[1,c,shape];centers[row,col]=[cx/16-col,cy/16-row];objects.append((int(c),shape,cx,cy,row,col))
 image=np.clip(image+r.normal(0,.035 if split not in ('contrast','fresh') else .09,image.shape),0,1).astype(np.float32)
 labels[:,:,0]=np.maximum(labels[:,:,0],0)
 # Query relation between two unique colors, large coordinate separations for unambiguous left/right.
 pairs=[(a,b) for a in objects for b in objects if a[0]!=b[0] and abs(a[2]-b[2])>5]
 q=pairs[int(r.integers(len(pairs)))] if pairs else None
 return image,labels,centers,objects,q
def batch(r,n,split):
 z=[draw(r,split) for _ in range(n)]
 return torch.from_numpy(np.stack([x[0] for x in z])),torch.from_numpy(np.stack([x[1] for x in z])),torch.from_numpy(np.stack([x[2] for x in z])),z
class Vision(nn.Module):
 def __init__(self,joint):
  super().__init__();self.joint=joint
  self.body=nn.Sequential(nn.Conv2d(3,16,3,2,1),nn.ReLU(),nn.Conv2d(16,24,3,2,1),nn.ReLU(),nn.Conv2d(24,32,3,2,1),nn.ReLU(),nn.Conv2d(32,48,3,2,1),nn.ReLU())
  self.head=nn.Conv2d(48,1+(C*S if joint else C+S)+2,1)
 def forward(self,x):return self.head(self.body(x)).permute(0,2,3,1)
class GrayVision(nn.Module):
 def __init__(self):
  super().__init__();self.joint=False
  def branch(ch):
   return nn.Sequential(nn.Conv2d(ch,12,3,2,1),nn.ReLU(),nn.Conv2d(12,20,3,2,1),nn.ReLU(),nn.Conv2d(20,24,3,2,1),nn.ReLU(),nn.Conv2d(24,32,3,2,1),nn.ReLU())
  self.spatial=branch(1);self.chromatic=branch(3);self.sh=nn.Conv2d(32,1+S+2,1);self.ch=nn.Conv2d(32,C,1)
 def forward(self,x):
  # Remove hue from spatial branch; no symbolic mask, no ground truth injected.
  gray=x.amax(dim=1,keepdim=True)
  z=self.sh(self.spatial(gray));c=self.ch(self.chromatic(x))
  return torch.cat((z[:,:1],c,z[:,1:]),dim=1).permute(0,2,3,1)
def loss(net,z,y,centers):
 o=y[...,0].float();m=o.bool();obj=F.binary_cross_entropy_with_logits(z[...,0],o,pos_weight=torch.tensor(3.))
 if net.joint:
  cls=F.cross_entropy(z[...,1:1+C*S][m],y[...,1][m]*S+y[...,2][m]);start=1+C*S
 else:
  cls=F.cross_entropy(z[...,1:1+C][m],y[...,1][m])+F.cross_entropy(z[...,1+C:1+C+S][m],y[...,2][m]);start=1+C+S
 return obj+cls+F.mse_loss(torch.sigmoid(z[...,start:start+2][m]),centers[m])
def evaluate(net,split,n=384,seed=18271):
 r=np.random.default_rng(seed);tp=fp=fn=bind=images=rel_ok=rel_n=0;distance=0.;ncenter=0;start=time.time()
 net.eval()
 with torch.no_grad():
  for i in range(0,n,32):
   x,y,cent,rows=batch(r,min(32,n-i),split);z=net(x);obj=(z[...,0]>0);m=y[...,0].bool()
   if net.joint:
    p=z[...,1:1+C*S].argmax(-1);pc=p//S;ps=p%S;sidx=1+C*S
   else:pc=z[...,1:1+C].argmax(-1);ps=z[...,1+C:1+C+S].argmax(-1);sidx=1+C+S
   pos=torch.sigmoid(z[...,sidx:sidx+2]);correct=obj&m&(pc==y[...,1])&(ps==y[...,2])
   tp+=int((obj&m).sum());fp+=int((obj&~m).sum());fn+=int((~obj&m).sum());bind+=int(correct.sum());distance+=float(((pos-cent)[obj&m]**2).sum());ncenter+=int((obj&m).sum())
   images+=int(((correct|~m).reshape(len(x),-1).all(1)&((obj==m).reshape(len(x),-1).all(1))).sum())
   for j,row in enumerate(rows):
    q=row[4]
    if q is None:continue
    a,b=q;rel_n+=1
    # No oracle cell lookup: select only independently predicted objects of queried colors.
    coords={}
    for qr in range(GRID):
     for qc in range(GRID):
      if obj[j,qr,qc]:
       c=int(pc[j,qr,qc]);coords.setdefault(c,[]).append(qc*16+float(pos[j,qr,qc,0])*16)
    if len(coords.get(a[0],[]))==1 and len(coords.get(b[0],[]))==1:
     rel_ok+=int((coords[a[0]][0]<coords[b[0]][0])==(a[2]<b[2]))
 return {'images':n,'all_objects_exact':images,'objects':tp+fn,'detected':tp,'false_presence':fp,'missed':fn,'correct_bound_attributes':bind,'center_rmse_px':math.sqrt(distance/max(1,ncenter))*16,'relation_correct':rel_ok,'relation_n':rel_n,'seconds':time.time()-start}
def train(mode,seed):
 torch.manual_seed(seed);r=np.random.default_rng(seed);net=GrayVision() if mode=='gray-separated' else Vision(False);optim=torch.optim.AdamW(net.parameters(),lr=.002);best=-1;best_state=None;hist=[]
 for step in range(1,1001):
  net.train();x,y,c,_=batch(r,48,'train');z=net(x);l=loss(net,z,y,c);optim.zero_grad();l.backward();nn.utils.clip_grad_norm_(net.parameters(),1.0);optim.step()
  if step in (100,300,600,1000):
   v=evaluate(net,'id',n=128,seed=33711);merit=v['correct_bound_attributes']/v['objects']-.2*v['false_presence']/v['objects'];hist.append({'step':step,'loss':float(l),'val':v});print(mode,seed,step,v['correct_bound_attributes'],v['objects'],flush=True)
   if merit>best:best=merit;best_step=step;best_state={k:x.detach().clone() for k,x in net.state_dict().items()}
 net.load_state_dict(best_state);file=O/f'vision-{mode}-{seed}.npz';np.savez(file,**{k.replace('.','__'):x.detach().numpy() for k,x in net.state_dict().items()})
 return {'seed':seed,'params':sum(p.numel() for p in net.parameters()),'step':best_step,'history':hist,'metrics':{sp:evaluate(net,sp) for sp in ('id','novel_pairs','crowded','contrast','fresh')}}
report={'note':'Procedural geometric scenes only. Compare shared factorized RGB backbone with separate grayscale spatial/shape and RGB color encoders, no oracle masks, same examples/updates. Fresh unseen combinations with stronger rotation and contrast. Relation from predictions. Parameter counts reported; no general vision claim.','runs':{}}
for mode in ('factorized','gray-separated'):
 report['runs'][mode]=[]
 for seed in (11,22,33):
  report['runs'][mode].append(train(mode,seed));(O/'result.json').write_text(json.dumps(report,indent=2))
print(json.dumps({k:[v['metrics'] for v in m] for k,m in report['runs'].items()},indent=2))
