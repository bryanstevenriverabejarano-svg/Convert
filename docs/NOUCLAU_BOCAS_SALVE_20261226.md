# Bocas originales de Salve (26 diciembre 2026)

Bryan proporcionó cuatro PNG transparentes de 1365×2048. La quinta imagen es una captura de la Salve actual y se usa solamente como referencia de reposo; no se añade al APK. La base actual `avatar/realistic/base.png` no se altera (SHA-256 `b2ec3020143d1de8758d4cc6864b7c8ab9ef452616c79ed54ffa0e8bc590180f`). Las variantes y demás animaciones tampoco se reemplazan.

| Fotograma | Expresión | Original | SHA-256 del original |
|---|---|---|---|
| B1 | cerrada | Salveb1.png | 958ea3a309671e2646fdd51db1db862fc0dd7374d0b4ec23a2d07bc1343d52c7 |
| B2 | entreabierta | salveb2.png | b6a09bc134e68ccdbe1712d38910422ae8f1d65029ec81aec729b21f8e638ddf |
| B3 | abierta | salveb3.png | 45e6b7c001a435f6f50ae7604857be6774d318e67e24a0c8d44e1d6f8e9bd3e3 |
| B4 | redondeada | Gemini_Generated_Image_3c0e9412510115c7.png | b458090970b48ba963062e11eadd8e23c345024dae38ba2ba81408d207fa3ad7 |

El atlas `astral_mouth_b1234.png` (70×160 RGBA) contiene cuatro recortes del mismo rectángulo de la base, [478,188,548,228], con bordes suaves y centro opaco. Solo la boca cambia al hablar, sin alternar cuerpos completos. La animación emplea amplitud de la voz y una cadencia de aproximación a vocales; no es una alineación fonética exacta. Al no hablar, se dibuja la base original. Los atlas H1–H3 antiguos permanecen disponibles para otras versiones.

Para regenerar con los originales entregados:

`python scripts/build_salve_mouth_atlas.py <carpeta_originales> app/src/main/assets/avatar/realistic/base.png app/src/main/assets/avatar/realistic/astral_mouth_b1234.png`

Verificación: `python scripts/verify_salve_sprites.py` y `bash scripts/test-salve-sprites.sh`.
