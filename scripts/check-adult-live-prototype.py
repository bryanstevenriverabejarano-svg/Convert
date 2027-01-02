from pathlib import Path
import json, hashlib, struct
root=Path("app/src/main/assets/avatar")
for retired in ("realistic_adult_preview", "realistic_inclinada", "realistic_abierto", "realistic_2610"):
    assert not (root/retired).exists(), retired
assert not (root/"growth/sleep-preview/adult_10.png").exists()
for folder in (root/"realistic_babel_20270101",root/"realistic_babel_look01_20270101"):
    m=json.loads((folder/"manifest.json").read_text(encoding="utf-8"))
    assert m["extends"]=="realistic"
    assert len(m["sheets"])==8
    for name,s in m["sheets"].items():
        raw=(folder/(name+".png")).read_bytes()
        assert hashlib.sha256(raw).hexdigest()==s["sha256"],name
        assert raw[:8]==bytes.fromhex("89504e470d0a1a0a")
        assert struct.unpack(">II",raw[16:24])==(s["width"],s["height"])
        assert raw[25]==6
        for x,y,r,b in s["frames"]:
            assert 0<=x<r<=s["width"] and 0<=y<b<=s["height"]
protected=json.loads(Path("docs/art/avatar/approved-continuity-20261231.json").read_text())["protected"]
for path,sha in protected.items():
    raw=(root/path.replace(chr(92),"/")).read_bytes()
    assert hashlib.sha256(raw).hexdigest()==sha,path
print(f"Verified retained adult sets, no retired assets and {len(protected)} protected illustrations.")

# New individually supplied corrected frames must be the exact full-size PNGs in the asset bundle.
wake=json.loads((root/'realistic/manifest.json').read_text(encoding='utf-8'))['sheets']['wake']
assert wake['width']==1344 and wake['height']==672 and len(wake['frames'])==3
for i in range(3,7):
    raw=(root/f'growth/sleep-preview/adult_0{i}.png').read_bytes()
    assert raw[:8]==bytes.fromhex('89504e470d0a1a0a') and struct.unpack('>II',raw[16:24])==(1024,1536) and raw[25]==6
