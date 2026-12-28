#!/usr/bin/env python3
"""Opt-in host evaluation of the same VAD model and current Salve Piper voice.
Requires numpy, onnxruntime==1.24.2, sherpa-onnx==1.13.8; supplies no user audio.
The model/data paths are pinned by SHA, all stimuli exist only in RAM. The optional
Java harness can compare the actual production wrapper on a host with working JNI.
"""
import argparse
import hashlib
import math
from pathlib import Path
import struct
import subprocess
import time
import numpy as np
import onnxruntime as ort
import sherpa_onnx

ROOT=Path(__file__).resolve().parents[1]
MODEL=ROOT/'app/src/main/assets/speech-presence/silero_vad_v6_2_3.onnx'
MODEL_SHA='1a153a22f4509e292a94e67d6f9b85e8deb25b4988682b7e174c65279d8788e3'
VOICE_SHA='f26006cd03e2d558966fa3c49cfa9361dfa22d72197d74b6b50437cb02b8faaf'
TOKENS_SHA='87c8ef66eae5473ed0cc0366b3964c736ca6c5f676c979522ea31234e47430b9'
PHRASES=['Hay cinco platos blancos sobre la mesa.','Mañana recogeré tres libros y una bufanda roja.',
         'El tren sale a las siete y llevo una mochila verde.','La carpeta naranja está debajo del vaso azul.',
         'Tengo siete naranjas y una taza blanca.','Sí.','No.','Hola.','¿Qué tal?']
NEGATIVES=['silencio exacto','ruido S263','ruido blanco','tono 440 Hz','zumbido 60+120 Hz','clics aislados','ráfagas tonales','ruido bajo','ruido filtrado']
VARIANTS=['original','nivel 10%','nivel 3%','nivel 1%','ruido +10 dB SNR','ruido 0 dB SNR','ruido -5 dB SNR']

def sha(path,expected):
    actual=hashlib.sha256(path.read_bytes()).hexdigest()
    if actual!=expected: raise ValueError(f'Unexpected SHA-256 for {path.name}: {actual}')

class JavaRandom:
    def __init__(self,seed): self.seed=(seed^0x5DEECE66D)&((1<<48)-1)
    def next(self,bits):
        self.seed=(self.seed*0x5DEECE66D+0xB)&((1<<48)-1)
        return self.seed>>(48-bits)
    def double(self):return ((self.next(26)<<27)+self.next(27))/(1<<53)

def quant(x): return np.floor(np.clip(x,-1,1)*32767+0.5).astype('<i2')
def resample(x,sr):
    # Same windowed-sinc resampler as SyntheticAudioFixture (no truncation).
    if sr==16000:return quant(x)
    count=int(math.floor(len(x)*16000.0/sr+0.5)); pos=np.arange(count)*sr/16000.; center=pos.astype(int)
    js=center[:,None]+np.arange(-15,17); dist=js-pos[:,None]; cutoff=min(1.,16000./sr)*.95
    valid=(js>=0)&(js<len(x))&(np.abs(dist)<16)
    weight=np.sinc(cutoff*dist)*(.5+.5*np.cos(np.pi*dist/16))*valid
    value=np.sum(x[np.clip(js,0,len(x)-1)]*weight,axis=1)/np.maximum(1e-12,np.sum(weight,axis=1))
    return quant(value)

def non_speech(kind):
    if kind==0:return np.zeros(48000,dtype='<i2')
    random=JavaRandom(4721 if kind==1 else 8731); recent=[0.0]*10; total=0.; values=[]
    for i in range(48000):
        t=i/16000.; unit=random.double()*2-1; white=unit*.12
        if kind==1:
            time_ms=i*1000//16000; env=.02 if time_ms<300 or time_ms>=2100 else (.12 if (time_ms//180)%2==0 else .03)
            x=unit*env
        elif kind==2:x=white
        elif kind==3:x=.12*math.sin(2*math.pi*440*t)
        elif kind==4:x=.2*math.sin(2*math.pi*60*t)+.06*math.sin(2*math.pi*120*t)
        elif kind==5:x=.6 if i>=1000 and (i-1000)%3200==0 else 0
        elif kind==6:x=(.12 if (i//2500)%2==0 else .02)*(math.sin(2*math.pi*330*t)+math.sin(2*math.pi*660*t))*.5
        elif kind==7:x=white*.04
        else:
            total+=white-recent[i%10];recent[i%10]=white;x=total*.3
        values.append(x)
    return quant(np.array(values))

def variant(pcm,phrase,which):
    if which==0:return pcm.copy()
    x=pcm.astype(np.float64)/32768
    if which<4:return quant(x*[.1,.03,.01][which-1])
    r=JavaRandom(900+phrase);noise=np.array([r.double()*2-1 for _ in x]);snr=[10,0,-5][which-4]
    gain=math.sqrt(np.sum(x*x)/max(1e-12,np.sum(noise*noise)))*10**(-snr/20)
    return quant(x+noise*gain)

def assess(sess,pcm):
    # Same gate thresholds and exact per-frame padding/64-sample context as Java.
    raw=pcm.astype(np.float64);peak=max(abs(raw));rms=math.sqrt(np.mean(raw*raw))
    if peak==0:return ('NO_SPEECH',0.,0,1.,0)
    gain=max(1.,min(16.,.075*32768/max(1.,rms),.85*32768/peak))
    x=(raw*gain/32768).astype(np.float32);state=np.zeros((2,1,128),np.float32);context=np.zeros((1,64),np.float32)
    run=longest=frames=0;run_peak=peak_p=0.;sustained=False
    for start in range(0,len(x),512):
        frame=np.zeros((1,512),np.float32);f=x[start:start+512];frame[0,:len(f)]=f
        inp=np.concatenate([context,frame],axis=1)
        y,state=sess.run(None,{'input':inp,'state':state,'sr':np.array(16000,np.int64)})
        p=float(y[0,0]);context=inp[:,-64:].copy();frames+=1;peak_p=max(peak_p,p)
        if p>=.30:
            run+=len(f);run_peak=max(run_peak,p);longest=max(longest,run)
            sustained|=run>=1536 and run_peak>=.50
        else:run=0;run_peak=0.
    verdict='SPEECH' if sustained else 'NO_SPEECH' if peak_p<.25 else 'UNCERTAIN'
    return verdict,peak_p,longest*1000//16000,gain,frames

def wav_bytes(pcm):
    payload=pcm.astype('<i2').tobytes()
    return struct.pack('<4sI4s4sIHHIIHH4sI',b'RIFF',36+len(payload),b'WAVE',b'fmt ',16,1,1,16000,32000,2,16,b'data',len(payload))+payload

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--voice-model',type=Path,required=True)
    parser.add_argument('--voice-data',type=Path,required=True,help='Directory containing tokens.txt and espeak-ng-data from the pinned sherpa voice archive')
    parser.add_argument('--repeats',type=int,default=1)
    parser.add_argument('--java-classpath',default=None,help='Optional compiled SpeechPresenceHostCheck + desktop ONNX + Gson classpath')
    parser.add_argument('--java-executable',default='java')
    args=parser.parse_args()
    if not 1<=args.repeats<=3:raise ValueError('repeats must be 1..3')
    sha(MODEL,MODEL_SHA);sha(args.voice_model,VOICE_SHA);sha(args.voice_data/'tokens.txt',TOKENS_SHA)
    source=(ROOT/'app/src/main/java/salve/core/voice/SpeechPresenceGate.java').read_text(encoding='utf-8')
    for contract in ['MIN_RUN_SAMPLES=1536','RUN_THRESHOLD=0.30f','PEAK_THRESHOLD=0.50f','NO_SPEECH_PEAK=0.25f','MAX_GAIN=16.0','TARGET_RMS=0.075','MAX_PEAK=0.85']:
        if contract not in source:raise ValueError('Host mirror stale: '+contract)
    opts=ort.SessionOptions();opts.intra_op_num_threads=1;opts.inter_op_num_threads=1
    sess=ort.InferenceSession(str(MODEL),sess_options=opts,providers=['CPUExecutionProvider'])
    vits=sherpa_onnx.OfflineTtsVitsModelConfig(model=str(args.voice_model),tokens=str(args.voice_data/'tokens.txt'),data_dir=str(args.voice_data/'espeak-ng-data'))
    tts=sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(vits=vits,num_threads=2,provider='cpu')))
    java=None
    if args.java_classpath:
        java=subprocess.Popen([args.java_executable,'-cp',args.java_classpath,'SpeechPresenceHostCheck',str(MODEL)],stdin=subprocess.PIPE,stdout=subprocess.PIPE)
    counts={k:0 for k in ['old_tp','old_fp','old_tn','old_fn','tp','fp','tn','fn','java_mismatch']}; failures=[]
    print(f'ONNX {ort.__version__}; exact TTS {VOICE_SHA}; CPU one thread; synthetic only; VAD model {MODEL_SHA}')
    def evaluate(label,expected,pcm):
        start=time.perf_counter();before=np.any(pcm!=0);verdict,peak,run,gain,frames=assess(sess,pcm);after=verdict=='SPEECH'
        counts['old_'+('tp' if expected and before else 'fn' if expected else 'fp' if before else 'tn')]+=1
        counts['tp' if expected and after else 'fn' if expected else 'fp' if after else 'tn']+=1
        if after!=expected:failures.append(label)
        if java:
            value=wav_bytes(pcm);java.stdin.write(struct.pack('>I',len(value))+value);java.stdin.flush()
            fields=java.stdout.readline().decode().strip().split('\t')
            if len(fields)!=6 or fields[0]!=verdict or abs(float(fields[1])-peak)>.002:counts['java_mismatch']+=1;print('JNI mismatch',fields)
        print(f'{label}: {verdict} peak={peak:.3f} run={run}ms gain={gain:.2f} frames={frames} host_ms={(time.perf_counter()-start)*1000:.0f}')
        pcm.fill(0)
    try:
        for i,label in enumerate(NEGATIVES):evaluate('non-speech '+label,False,non_speech(i))
        for repeat in range(args.repeats):
            for i,phrase in enumerate(PHRASES):
                audio=tts.generate(phrase,sid=1,speed=1.0);samples=np.array(audio.samples)
                original=resample(samples,audio.sample_rate);samples.fill(0)
                try:
                    for j,label in enumerate(VARIANTS):evaluate(f'voice {repeat+1}/{phrase}/{label}',True,variant(original,i,j))
                finally:original.fill(0)
    finally:
        if java:
            java.stdin.write(struct.pack('>I',0));java.stdin.flush();java.stdin.close()
            if java.wait(timeout=10)!=0:counts['java_mismatch']+=1
    print('SUMMARY',counts,'false outcomes:',failures)
    print('Synthetic voice generation is stochastic; tests are not human-speech accuracy or identity proof.')
    return 1 if counts['fp'] or counts['java_mismatch'] else 0

if __name__=='__main__':raise SystemExit(main())