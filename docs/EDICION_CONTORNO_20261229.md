# Edición de contornos a partir de una propuesta (29/12/2026)

Salve propuso añadir un contorno azul a la manzana roja. Al pedirle que lo
hiciera, #770 contestó que lo había cambiado, pero solo ejecutó una
conversación, sin tarjeta de dibujo ni recibo real de edición.

Esta etapa añade una operación general de color de contorno para un objeto
exacto ya rellenado y visible en la sesión. Por ejemplo:
- Pinta una manzana de rojo (en dos pasos si es necesario).
- Cambia solo el contorno de la manzana a azul y conserva el relleno rojo.
- Haz tu propuesta con la manzana: cambia solo el contorno a azul y conserva el relleno rojo.

No es una plantilla de manzana: también funciona con cualquier otro motivo
único que tenga una región rellena coincidente con un trazo cerrado único.
Conserva todas las coordenadas, todos los demás trazos, y el relleno y sus
puntos. La selección usa comparación de coordenadas, no redibujo ni predicción
de una línea. Si el relleno declarado no coincide, el nombre es distinto, la
vista temporal caducó o existen dos contornos iguales, no ejecuta la edición.
El color solo se aplica al trazo identificado; los demás mantienen su estilo.

La copia es temporal (la misma política de vista de la pintura existente).
Conserva los permisos del controlador y las comprobaciones de cancelación.
No busca imágenes, guarda recuerdos, modifica dibujos archivados ni impone
una preferencia estética. El resultado pasa por el renderizador real de
chat/visor/PDF, también durante el trazado; los índices de origen se conservan
cuando la animación ignora trazos degenerados. El archivo histórico no acepta
la extensión temporal de color, y los snapshots anteriores siguen legibles.

Validación local de código: 36 pruebas JVM afectadas, incluido el motivo de
manzana de fábrica, otras formas, preservación de coordenadas y relleno,
caducidad, discrepancia, dos contornos, selección tras trazo degenerado y
control de autorización. Se añade una prueba Android de píxeles real; se
requiere compilación y prueba física para confirmar que el borde azul y el
interior rojo se vean en el dispositivo.
