"""Exact-payload sharing: fabricated records only, preserve distinct episodes and provenance."""
import tempfile,sqlite3,pathlib,random,hashlib,time,json,statistics
p=pathlib.Path(__file__).parent
N=3000
rng=random.Random(811)
res=[]
def db(path,mode):
 c=sqlite3.connect(path);c.execute('PRAGMA foreign_keys=ON')
 if mode=='direct':c.executescript('CREATE TABLE episode(id INTEGER PRIMARY KEY, at INTEGER, context INTEGER, body TEXT NOT NULL);')
 else:c.executescript('CREATE TABLE payload(hash BLOB PRIMARY KEY, body TEXT NOT NULL) WITHOUT ROWID; CREATE TABLE episode(id INTEGER PRIMARY KEY, at INTEGER, context INTEGER, hash BLOB NOT NULL REFERENCES payload(hash)); CREATE INDEX refs ON episode(hash);')
 return c
def digest(s):return hashlib.sha256(s.encode()).digest()
def insert(c,i,body,mode):
 if mode=='direct':c.execute('INSERT INTO episode VALUES(?,?,?,?)',(i,i*1000,i%9,body))
 else:
  h=digest(body);c.execute('INSERT OR IGNORE INTO payload VALUES(?,?)',(h,body));assert c.execute('SELECT body FROM payload WHERE hash=?',(h,)).fetchone()[0]==body
  c.execute('INSERT INTO episode VALUES(?,?,?,?)',(i,i*1000,i%9,h))
for size in [64,512,4096]:
 for repeat in [0,.5,.9]:
  unique=max(1,int(N*(1-repeat)));bodies=[f'fictional episode body {i:04d} '+''.join(rng.choices('abcdefghijklmnopqrstuvwxyz ',k=max(0,size-29))) for i in range(unique)];ids=list(range(unique))+[rng.randrange(unique) for _ in range(N-unique)];rng.shuffle(ids)
  with tempfile.TemporaryDirectory(prefix='salve-payload-lab-') as tmp:
   stats={}
   for mode in ('direct','shared'):
    path=pathlib.Path(tmp)/(mode+'.sqlite');c=db(path,mode);start=time.perf_counter()
    with c:
     for i,v in enumerate(ids,1):insert(c,i,bodies[v],mode)
    store_ms=(time.perf_counter()-start)*1000
    query='SELECT id,at,context,body FROM episode ORDER BY id' if mode=='direct' else 'SELECT episode.id,at,context,body FROM episode JOIN payload USING(hash) ORDER BY episode.id'
    start=time.perf_counter();rows=c.execute(query).fetchall();read_ms=(time.perf_counter()-start)*1000
    assert rows==[(i,i*1000,i%9,bodies[v]) for i,v in enumerate(ids,1)]
    n=c.execute('SELECT count(*) FROM '+('episode' if mode=='direct' else 'payload')).fetchone()[0]
    if mode=='shared':assert n==unique
    c.close();stats[mode]={'bytes':path.stat().st_size,'write_ms':round(store_ms,2),'read_ms':round(read_ms,2),'stored_bodies':n}
   out={'text_bytes':size,'repeated_fraction':repeat,'rows':N,'unique_bodies':unique,'direct':stats['direct'],'shared':stats['shared'],'saved_pct':round(100*(1-stats['shared']['bytes']/stats['direct']['bytes']),2)};res.append(out);print(out['text_bytes'],repeat,'saved',out['saved_pct'],'%',flush=True)
# explicit removal must not remove a common payload until the last independent episode is gone.
with tempfile.TemporaryDirectory(prefix='salve-payload-delete-') as tmp:
 c=db(pathlib.Path(tmp)/'test.sqlite','shared');withrows='shared';insert(c,1,'same synthetic story',withrows);insert(c,2,'same synthetic story',withrows);c.commit();h=digest('same synthetic story')
 with c:c.execute('DELETE FROM episode WHERE id=1');c.execute('DELETE FROM payload WHERE hash=? AND NOT EXISTS(SELECT 1 FROM episode WHERE hash=?)',(h,h))
 assert c.execute('SELECT count(*) FROM payload').fetchone()[0]==1 and c.execute('SELECT count(*) FROM episode').fetchone()[0]==1
 with c:c.execute('DELETE FROM episode WHERE id=2');c.execute('DELETE FROM payload WHERE hash=? AND NOT EXISTS(SELECT 1 FROM episode WHERE hash=?)',(h,h))
 assert c.execute('SELECT count(*) FROM payload').fetchone()[0]==0
 c.close()
print(json.dumps({'scope':'synthetic exact-byte payload sharing only; PC SQLite, not actual Salve', 'all_roundtrip_exact':True,'reference_deletion':'pass','profiles':res},indent=2));print('All 27000 independent episodes reproduced exactly. Shared-payload deletion references verified.',flush=True)

