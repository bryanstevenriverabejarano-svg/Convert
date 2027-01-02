#!/usr/bin/env python3
"""Verify the actual packaged RGBA pixels and the renderer's frame regions."""
import hashlib
import statistics
import json
from pathlib import Path
from PIL import Image, ImageOps

ROOT = Path(__file__).resolve().parents[1]
# avatar/realistic = Salve actual; avatar/realistic_v1 = su primer cuerpo, conservado en el Vestuario.
BODIES = ('realistic', 'realistic_v1')
total = 0
for body in BODIES:
  ASSETS = ROOT / 'app/src/main/assets/avatar' / body
  manifest = json.loads((ASSETS / 'manifest.json').read_text())
  assert 'base' in manifest['sheets'], (body, 'missing base sheet')
  if 'extends' in manifest:  # variante: el resto de hojas son las de su cuerpo principal
    assert manifest['extends'] in BODIES and manifest['extends'] != body, (body, 'extends')
  for extra in ('astral.json', 'astral_eyes.png', 'astral_glow.png'):
    assert (ASSETS / extra).is_file(), (body, extra)
  rig = json.loads((ASSETS / 'astral.json').read_text())
  with Image.open(ASSETS / 'base.png') as base_image:
    assert rig['size'] == list(base_image.size), (body, 'astral rig does not match base.png')
  if 'mouthBox' in rig:
    x0, y0, x1, y1 = rig['mouthBox']
    count = len(rig['mouthFrames'])
    # El cuerpo actual tiene cuatro expresiones de Bryan; las variantes conservan sus atlas.
    mouth_file = 'astral_mouth_b1234.png' if count == 4 else ('astral_mouth_h123.png' if count == 3 else 'astral_mouth.png')
    with Image.open(ASSETS / mouth_file) as mouth:
      # PNG RGBA o con paleta y transparencia: Android los decodifica con alfa igual.
      alpha = mouth.convert('RGBA').getchannel('A').getextrema()
      assert mouth.size == (x1 - x0, (y1 - y0) * len(rig['mouthFrames'])), (body, 'mouth frames')
      assert alpha[0] < 255, (body, 'mouth frames without transparency')
      if count == 4:
        assert body == 'realistic' and rig['mouthFrames'] == ['b1', 'b2', 'b3', 'b4']
        rgba = mouth.convert('RGBA')
        h = y1 - y0
        frames = [rgba.crop((0, i*h, rgba.width, (i+1)*h)) for i in range(count)]
        assert len({hashlib.sha256(f.tobytes()).hexdigest() for f in frames}) == 4, 'identical authored mouths'
        for frame in frames:
          a = frame.getchannel('A')
          assert a.getextrema() == (0, 255), 'mouth overlay must blend and cover'
          assert a.getpixel((0, 0)) == 0 and a.getpixel((frame.width-1, h-1)) == 0, 'mouth corners must be transparent'
  for name, spec in manifest['sheets'].items():
      if name == 'base_hd' or name.startswith('view_hd_'):
          assert body == 'realistic', (body, name, 'HD view belongs to the current authored body')
          assert name in {'base_hd', *{f'view_hd_0{i}' for i in range(2, 9)}}, name
          w, h = spec['width'], spec['height']
          assert w >= 1024 and h >= 1536 and abs(w / h - 2 / 3) < 0.01, (name, 'resolution/aspect')
          assert spec['frames'] == [[0, 0, w, h]] and spec['frameHeights'] == [h], name
          assert .35 <= spec['anchorX'] <= .65, name
          if name == 'base_hd':
              assert spec['anchorX'] == .5, (name, 'living front centered')
              sample = 1
              while w // sample >= 2048 and h // sample >= 3072 and w % (sample * 2) == 0 and h % (sample * 2) == 0:
                  sample *= 2
              dw, dh = w // sample, h // sample
              target_h = min(dh, 1536)
              target_w = int(dw * target_h / dh + .5)
              assert [target_w, target_h] == rig['size'], (name, 'HD texture must align to rig')
      if 'alternate' in spec:
          alt = spec['alternate']
          assert body == 'realistic' and name in {'view_hd_07','view_hd_08'}
          assert alt['file'] == name + '_new.png' and (alt['width'], alt['height']) == (1024,1536)
          assert alt['frames'] == [[0,0,1024,1536]] and alt['frameHeights'] == [1536]
          assert .35 <= alt['anchorX'] <= .65
          alternative = ASSETS / alt['file']
          assert hashlib.sha256(alternative.read_bytes()).hexdigest() == alt['sha256']
          with Image.open(alternative) as art:
              assert art.mode == 'RGBA' and art.size == (1024,1536)
              hist = art.getchannel('A').histogram()
              assert hist[0] > art.width * art.height * .25
              assert sum(hist[240:]) > art.width * art.height * .10
      path = ASSETS / (name + '.png')
      assert hashlib.sha256(path.read_bytes()).hexdigest() == spec['sha256'], name
      with Image.open(path) as image:
          image.load()
          assert image.mode == 'RGBA', name
          assert image.size == (spec['width'], spec['height']), name
          geometry = spec.get('turnGeometry')
          if geometry:
              assert body == 'realistic' and geometry['collection'] == 'original_gaze_360'
              assert 'eyeOverlay' not in spec and 'alternate' not in spec
              selected = {
                  'base_hd': '5426a0baf8e2f6364e0fd789fc245bd096f4c1b8acd09116ed6a9215ad8e5773',
                  'view_hd_02': '67c71c128880c91667b9a68b30b4d7d497afb48ec4c6d3d991ccfca18bfc977c',
                  'view_hd_03': '4aa65e821ea032a0eafe448c28f6cdf947d9de5e44968f83a2607e90feef6c92',
                  'view_hd_04': '9a0e09d0fb68f8f1251031f0e4ac68cd92c7c52ef754328d0cb7faef0a0e2912',
                  'view_hd_05': '90247bc72959d8c490cb7aac8f64e0003f82a8cff9d4d4226c1e391d9c3335f5',
                  'view_hd_06': 'dc1cf137a5358a76627209ca8a2ae6d6766105b5dd19451ca515e73ceb0ebed1',
                  'view_hd_07': '7eac9a2555a0e4d61d7689a455b57c935e9059a86c2676cd1784cfb4684862fe',
                  'view_hd_08': '4273261b5d14457b34e93e341beb5f54445b9461f158ed6f28c735930d16dbc2',
              }
              assert spec['sha256'] == selected[name], (name, 'approved exact PNG')
              alpha = image.getchannel('A')
              left, top, right, bottom = alpha.point(lambda n: 255 if n >= 240 else 0).getbbox()
              vl, vt, vr, vb = alpha.point(lambda n: 255 if n >= 16 else 0).getbbox()
              assert (top, bottom, vl, vr) == (geometry['opaqueTop'], geometry['opaqueBottom'], geometry['visibleLeft'], geometry['visibleRight'])
              rows = []
              for y in range(bottom-round(image.height*110/1536), bottom-round(image.height*8/1536)):
                  xs = [x for x in range(image.width) if alpha.getpixel((x,y)) >= 240]
                  if xs:
                      rows.append((min(xs)+max(xs))/2+.5)
              foot = image.width/2 if name == 'base_hd' else statistics.median(rows)
              assert foot == geometry['footCenterX'] and abs(foot/image.width-spec['anchorX']) < 1e-6
              assert 2*max(foot-vl,vr-foot)*1508/(bottom-top) < 1536*.76, 'stage silhouette envelope'
              if name in ('view_hd_04', 'view_hd_08'):
                  opposite = 'view_hd_06' if name == 'view_hd_04' else 'view_hd_02'
                  assert spec['mirrorOf'] == opposite
                  with Image.open(ASSETS/(opposite+'.png')) as other:
                      assert image.tobytes() == ImageOps.mirror(other).tobytes(), 'exact authorized opposite'
          if body == 'realistic' and name == 'base_hd' and spec.get('calibration') == 'front_original_gaze':
              assert spec['sha256'] == '5426a0baf8e2f6364e0fd789fc245bd096f4c1b8acd09116ed6a9215ad8e5773'
              assert spec['previousSha256'] == 'bda5b05690500cada804ca9ab707c7c23428123b829c3a4621fc5267a26d8d0c'
              assert path.stat().st_size == 2488793, 'approved original source bytes'
              alpha = image.getchannel('A')
              hist = alpha.histogram()
              assert hist[0] == 704304 and sum(hist[240:]) == 703608, 'restored original actual alpha'
              assert alpha.getpixel((0,0)) == 0
              # The source artwork remains byte-for-byte; verify the transient closed
              # eyelid placement (440,141) covers the actual blue iris of both eyes.
              with Image.open(ASSETS/'astral_eyes.png') as eye_atlas:
                  eyes = eye_atlas.convert('RGBA')
                  for box, cx, cy in [((450,145,505,184),478,167),((520,145,580,184),546,168)]:
                      iris = []
                      for y in range(box[1],box[3]):
                          for x in range(box[0],box[2]):
                              red,green,blue,a = image.getpixel((x,y))
                              if a>200 and blue>110 and blue>red+40 and blue>green*1.1 and green>red+14:
                                  iris.append((x,y))
                      assert len(iris)>100
                      assert abs(statistics.mean(x for x,y in iris)-cx)<1
                      assert abs(statistics.mean(y for x,y in iris)-cy)<1
                      for x,y in iris:
                          xx,yy=x-440,y-141
                          assert 0<=xx<150 and 0<=yy<42
                          t=max(0,min(1,xx/7,(149-xx)/7,yy/5,(41-yy)/5,(yy-7)/6,(abs(xx+.5-75)-6)/6))
                          assert round(eyes.getpixel((xx,yy+42))[3]*t*t*(3-2*t))>=230, 'blink leaves iris visible'
          if 'eyeOverlay' in spec:
              patch = spec['eyeOverlay']
              assert body == 'realistic' and name in {'view_hd_02','view_hd_03','view_hd_04','view_hd_06','view_hd_07','view_hd_08'}
              assert patch['file'] == name + '_eyes.png'
              x, y, w, h = (patch[k] for k in ('x','y','width','height'))
              assert 0 < w <= 256 and 0 < h <= 160 and 0 <= x <= image.width - w and 0 <= y <= image.height - h
              patch_path = ASSETS / patch['file']
              assert hashlib.sha256(patch_path.read_bytes()).hexdigest() == patch['sha256']
              with Image.open(patch_path) as eyes:
                  assert eyes.mode == 'RGBA' and eyes.size == (w, h)
                  original = image.crop((x, y, x + w, y + h))
                  assert eyes.getchannel('A').tobytes() == original.getchannel('A').tobytes(), (name, 'alpha changed')
                  assert eyes.convert('RGB').tobytes() != original.convert('RGB').tobytes(), (name, 'empty correction')
          alpha = image.getchannel('A')
          histogram = alpha.histogram()
          # Las ilustraciones de rodillas (wake) llenan su celda con el pelo: 25 % de fondo transparente basta
          # para distinguir un sprite recortado de una imagen con fondo.
          assert histogram[0] > image.width * image.height * .25, (name, 'background is not transparent')
          assert sum(histogram[240:]) > image.width * image.height * .10, (name, 'missing opaque character')
          for index, (left, top, right, bottom) in enumerate(spec['frames']):
              assert 0 <= left < right <= image.width and 0 <= top < bottom <= image.height
              assert spec['frameHeights'][index] > 0
              region = alpha.crop((left, top, right, bottom))
              assert region.getextrema()[1] >= 240, (name, index, 'empty frame')
          total += path.stat().st_size
          print(f'{body}/{name}: RGBA {image.width}x{image.height}, {len(spec["frames"])} valid frames')
assert not (ROOT / 'app/src/main/assets/avatar3d').exists(), 'Retired 3D viewer is still bundled'
assert 'PrepareSalve3dAssets' not in (ROOT / 'app/build.gradle').read_text()
print(f'PASS: transparent sprites, source rectangles and SHA-256; {total / 1048576:.2f} MiB total')

# Owner-approved four frame replacements: exact three retained wake cells, new individual art shared by gallery/live.
continuity=json.loads((ROOT/'docs/art/avatar/approved-continuity-20261231.json').read_text(encoding='utf-8'))
repair=continuity['owner_authorized_replacement']
with Image.open(ROOT/'app/src/main/assets/avatar/realistic/wake.png') as wake:
    assert wake.size==(1344,672)
    cells=[hashlib.sha256(wake.convert('RGBA').crop((i*448,0,(i+1)*448,672)).tobytes()).hexdigest() for i in range(3)]
    assert cells==repair['retainedWakeCellsRGBA_SHA256'], 'preserved wake pixels changed'
for i in range(3,7):
    path=ROOT/f'app/src/main/assets/avatar/growth/sleep-preview/adult_0{i}.png'
    with Image.open(path) as im:
        assert im.size==(1024,1536) and im.mode=='RGBA',path
        assert im.getpixel((0,0))[3]==0,path
        # Approved art uses near-opaque alpha (not necessarily exact 255).
        # Apply the same coverage requirements as the original wake atlas.
        hist=im.getchannel('A').histogram()
        assert hist[0] > im.width * im.height * .25, (path, 'background is not transparent')
        assert sum(hist[240:]) > im.width * im.height * .10, (path, 'missing opaque character')

# Include the exact current adult turntable and preserved wake/retired-body checks in standard CI.
import runpy
runpy.run_path(str(ROOT/'scripts/check-adult-live-prototype.py'),run_name='__main__')
