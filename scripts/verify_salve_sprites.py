#!/usr/bin/env python3
"""Verify the actual packaged RGBA pixels and the renderer's frame regions."""
import hashlib
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
# avatar/realistic = Salve actual; avatar/realistic_v1 = su primer cuerpo, conservado en el Vestuario.
BODIES = ('realistic', 'realistic_inclinada', 'realistic_abierto', 'realistic_2610', 'realistic_v1')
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
          if body == 'realistic' and name == 'base_hd' and spec.get('calibration') == 'front_v20':
              assert spec['sha256'] == 'bda5b05690500cada804ca9ab707c7c23428123b829c3a4621fc5267a26d8d0c'
              assert spec['previousSha256'] == '121e24f59ec974b5cf03fb980632de78cc1f00ef378a056e969b628f10948c29'
              assert path.stat().st_size == 2299438, 'approved V20 source bytes'
              alpha = image.getchannel('A')
              hist = alpha.histogram()
              assert hist[0] == 707312 and sum(hist[240:]) == 766456, 'V20 actual source alpha'
              assert alpha.getpixel((0,0)) == 0 and alpha.getpixel((512,1535)) < 10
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
