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

# Owner-authorized adult armor replacement (2027-01-02).
from PIL import Image
import statistics, re
record=json.loads(Path("docs/art/avatar/approved-continuity-20261231.json").read_text(encoding="utf-8"))["owner_authorized_babel_armour_20270102"]
folder=root/"realistic_babel_look01_20270101"
manifest=json.loads((folder/"manifest.json").read_text(encoding="utf-8"))
names=["base"]+[f"view_hd_0{i}" for i in range(2,9)]
java=Path("app/src/main/java/salve/avatar/AvatarAdultTurnaround.java").read_text(encoding="utf-8")
for field,key in [("TOP","opaqueTop"),("BOTTOM","opaqueBottom"),("FEET_X","footCenterX"),("LEFT","visibleLeft"),("RIGHT","visibleRight")]:
    expected=[manifest["sheets"][name]["turnGeometry"][key] for name in names]
    match=re.search(r"\b"+field+r"=\{([^}]+)\}",java)
    assert match and [int(x) for x in match.group(1).split(",")]==expected, field
for name in names:
    p=folder/(name+".png")
    sha=hashlib.sha256(p.read_bytes()).hexdigest()
    assert sha==(record["newSHA256"]|record["retainedSHA256"])[name],name
    with Image.open(p) as im:
        assert im.size==(1024,1536) and im.mode=="RGBA"
        a=im.getchannel("A");hist=a.histogram()
        assert hist[0]>.25*im.width*im.height and sum(hist[240:])>.1*im.width*im.height
        if name in record["newSHA256"]:
            l,t,r,b=a.point(lambda n:255 if n>=128 else 0).getbbox()
            g=manifest["sheets"][name]["turnGeometry"]
            assert (l,t,r,b)==(g["visibleLeft"],g["opaqueTop"],g["visibleRight"],g["opaqueBottom"]),name
            rows=[]
            for y in range(b-110,b-8):
                xs=[x for x in range(a.width) if a.getpixel((x,y))>=128]
                if xs:rows.append((min(xs)+max(xs))/2+.5)
            assert round(statistics.median(rows))==g["footCenterX"],name
            assert abs(manifest["sheets"][name]["anchorX"]-g["footCenterX"]/1024)<1e-8,name
gallery=Path("app/src/main/java/salve/presentation/ui/AvatarEvolutionGallery.java").read_text(encoding="utf-8")
assert not any(token in gallery for token in ("┬","├","Ô")), "broken Spanish UI text"
print("Approved new front and four angles; three exact retained rear views; shape, alpha and Spanish labels verified")
