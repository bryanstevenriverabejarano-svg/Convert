# Colección 360 V20

Ocho vistas aprobadas para el cuerpo actual de Salve. La frontal V20 queda intacta, y la vista trasera 05 conserva exactamente el PNG histórico adjuntado por Bryan (1365x2048). La vista 06 es el archivo original adjuntado por Bryan, idéntico al histórico slot 04; se traslada sin modificar al slot 06. La vista 04 es el reflejo exacto autorizado de 06. La estrella y todos los demás detalles se reflejan. No se aplica el parche de ojos ni las alternativas anteriores sobre las nuevas vistas. Los PNG históricos siguen en Git; los ficheros auxiliares y atlas G1–G4 no se borran.

## Escala visual y pivote

Los PNG mantienen sus dimensiones y bytes originales. Se mide el intervalo vertical de píxeles alfa >= 240 (no se confunde altura de lona con la del personaje), y se alinea al intervalo de la V20 frontal [5,1525) en un sistema de 1536 unidades. Se calcula un único factor isotrópico 1520/(alto opaco) por fuente; no hay estiramiento X/Y independiente ni reconstrucción anatómica. El punto de apoyo se estima por la mediana de los centros de las filas de pies en el tramo 110 a 8 píxeles equivalentes por encima de la base opaca. Se usa el centro de píxel (+0.5). No se emplea el centro del pelo ni la anchura del fondo. La base compartida es y=1525 y el pivote horizontal se alinea con el centro del monitor.

| Vista | Tamaño fuente | Alfa>=240 top/bottom | Pivote de pie X fuente |
|---|---|---|---|
| 01 frontal |1024x1536|5 / 1525|512|
| 02 |1024x1536|6 / 1525|554.75|
| 03 |1024x1536|12 / 1506|562|
| 04 espejo |1365x2048|12 / 2036|701.25|
| 05 histórica |1365x2048|40 / 2027|682.5|
| 06 original |1365x2048|12 / 2036|663.75|
| 07 |1024x1536|11 / 1505|411|
| 08 |1024x1536|4 / 1515|447.75|

Se comprueba el límite horizontal de la silueta visible (alfa >=16) respecto a ese pivote; la galería usa el mayor envelope de toda la colección, para que una vista lateral no se encoja en un panel estrecho. En el monitor se conserva la escala V20 y la línea plantar. Si alguna vista no tiene geometría válida, no se activa la normalización de colección. Las otras versiones de vestuario mantienen la ruta anterior. El cálculo se realiza al cargar la colección, no en cada cuadro.

Los cuatro giros intermedios históricos G1–G4 se conservan para los cuerpos históricos y respaldo; la colección V20 completa no los muestra ni siquiera durante giro automático. Los mismos intervalos temporales del giro resuelven a los ocho ángulos aprobados sin mezclar arte anterior. La rotación manual y vista 360 de galería permanecen intactas. No se genera interpolación entre ilustraciones; los ocho ángulos siguen siendo cuadros discretos. Las ilustraciones independientes siguen siendo 2D; conservar altura y pivote no demuestra una malla anatómica 3D ni idénticas proporciones de cada región.

Validaciones: pruebas JVM de geometría, galería estrecha y ancha, línea plantar y pivote, frontal exacta, ángulos y animación; verificador Python compara hashes aprobados, límites alfa y la totalidad de píxeles RGBA reflejados entre 04 y 06. La validación visual en Android se realiza después de instalar la APK.