from pathlib import Path
import json, hashlib, struct
root=Path("app/src/main/assets/avatar")
folder=root/"realistic_adult_preview"
m=json.loads((folder/"manifest.json").read_text(encoding="utf-8"))
assert m["extends"]=="realistic"
assert len(m["sheets"])==11
for name,s in m["sheets"].items():
    raw=(folder/(name+".png")).read_bytes()
    assert hashlib.sha256(raw).hexdigest()==s["sha256"],name
    assert raw[:8]==bytes.fromhex("89504e470d0a1a0a"),name
    w,h=struct.unpack(">II",raw[16:24])
    assert (w,h)==(s["width"],s["height"]),name
    assert raw[25]==6,name
    assert len(s["frames"])==len(s["frameHeights"])
    for x,y,r,b in s["frames"]:
        assert 0<=x<r<=w and 0<=y<b<=h,name
    if "turnGeometry" in s:
        g=s["turnGeometry"]
        assert .35<=s["anchorX"]<=.65 and abs(s["anchorX"]-g["footCenterX"]/w)<1e-6
        assert g["opaqueBottom"]-g["opaqueTop"]>=.90*h
for name in ("walk","walk_inbetween","poses"):
    assert len(m["sheets"][name]["frames"])==8
protected=json.loads(Path("docs/art/avatar/approved-continuity-20261231.json").read_text())["protected"]
for path,sha in protected.items():
    raw=(root/path.replace(chr(92),"/")).read_bytes()
    assert hashlib.sha256(raw).hexdigest()==sha,path
print(f"Verified {len(m['sheets'])} prototype assets and {len(protected)} protected illustrations.")
