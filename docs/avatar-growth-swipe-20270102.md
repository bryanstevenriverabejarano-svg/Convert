# Comparación visual de las cinco etapas

Prototipo de galería no equipada. Arrastre corto: giro por vistas revisadas; arrastre largo: etapa adyacente; gesto vertical: desplazamiento del contenedor. Botones accesibles conservados. No cambia la fecha digital, el cuerpo activo, la memoria, permisos ni animaciones originales.

Disponibilidad: bebé 8/8 (135 y 225 generadas por Lumen a partir de referencias existentes, JPG 832x1248 con alfa extraída y escalado a 1024x1536), niña 1/8 y adolescente 3/8 (dos perfiles neutrales generados por Lumen, alfa verificada; frontales y expresiones originales conservadas), adulta Babel 8/8 ya existente, Mecha madura 8/8 nuevas. Las vistas ausentes se indican, no se falsifican mediante espejo. Propuesta incompleta: conservar como borrador; no fusionar hasta revisión física y decisión sobre el resto de vistas.

Pruebas: 5 JUnit focalizadas, 18 aserciones JS, 10 gestos simulados en navegador real y 28 imágenes cargadas con dimensiones verificadas, 0 errores JS. El ensayo JVM de UI usó stub de la galería de expresiones; primer y segundo commit CI 3/3 éxito, nuevo commit CI pendiente. Originales de dormir/despertar no se modifican.
