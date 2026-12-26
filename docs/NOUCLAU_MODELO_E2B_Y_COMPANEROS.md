# Modelo principal E2B y compañeros verificados de visión, audio y voz

En un móvil se observó un trabajo etiquetado para visión que devolvía éxito
con el resultado del modelo de texto: ningún archivo multimodal se había
creado. WorkManager encadena trabajos con APPEND y puede sobrescribir entradas
con la salida del trabajador anterior. La etiqueta inmutable de cada trabajo
es la identidad de su petición; el dato opcional de progreso/resultado no debe
designar el siguiente modelo.

La cola ahora resuelve el destino por su propia etiqueta (con clave de entrada
separada, y compatibilidad con solicitudes antiguas no etiquetadas), rechaza
contradicciones explícitas y verifica que el evento Completed corresponde al
ID, nombre y tamaño exactos del artefacto cuyo SHA-256 comprobó el descargador.
No se anuncia «listo» para ver u oír solo por haber instalado el componente.
Un archivo incompleto vuelve a pedirse mediante la cola Wi-Fi existente.

E2B sin censura sigue siendo el texto por defecto y su mmproj es su componente
de ojos y oídos. E4B solo se selecciona explícitamente; ya no se activa
automáticamente por el tamaño total de RAM. No se eliminan modelos que ya
estén descargados ni se cambian las opciones explícitas del dueño. La voz
neuronal conserva su ruta de descarga y la preferencia del usuario.

Verificación local: siete pruebas JVM de la política de preparación, incluidas
identidades de trabajos encadenados y archivos inexistentes/incorrectos.
La comprobación de descarga no prueba por sí sola la capacidad multimedia. La
validación física posterior de visión E2B logró resultados correctos; la
prueba de audio y de E4B sigue pendiente (véase documento enlazado).


La arquitectura multimodal y sus resultados físicos posteriores se documentan en
[Salve: modelos locales, ojos, oídos y reparto de cómputo](NOUCLAU_MULTIMODAL_RUNTIME_Y_VALIDACION.md).
