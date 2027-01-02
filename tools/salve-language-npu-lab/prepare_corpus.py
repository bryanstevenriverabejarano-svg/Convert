import urllib.request,pathlib,re,hashlib,json,unicodedata
R=pathlib.Path(__file__).parent
manifest=json.loads((R/'corpus_expected.json').read_text())
out=[]
for d in manifest:
 i=d['id'];url=d['url'];local=R/f"{i}-raw.txt"
 if local.exists():raw=local.read_bytes()
 else:
  req=urllib.request.Request(url,headers={'User-Agent':'SalveResearchLab/1.0'})
  with urllib.request.urlopen(req,timeout=40) as f:raw=f.read(8_000_001)
 assert len(raw)<8_000_001
 s=raw.decode('utf-8-sig')
 a=re.search(r'^\*\*\* START OF (?:THE|THIS) PROJECT GUTENBERG EBOOK.*?\*\*\*\s*$',s,re.M|re.I);b=re.search(r'^\*\*\* END OF (?:THE|THIS) PROJECT GUTENBERG EBOOK.*?\*\*\*\s*$',s,re.M|re.I)
 if not a or not b or b.start()<=a.end(): raise ValueError(f'No markers: {i}')
 data=unicodedata.normalize('NFC',s[a.end():b.start()].replace('\r\n','\n')).strip().encode('utf-8')
 assert hashlib.sha256(data).hexdigest()==d['sha256'],f'Corpus content changed: {i}'
 (R/f'{i}.txt').write_bytes(data)
 out.append(dict(d,observed_raw_sha256=hashlib.sha256(raw).hexdigest()))
 print(i,d['lang'],d['split'],len(data),flush=True)
(R/'corpus.json').write_text(json.dumps(out,indent=2))
