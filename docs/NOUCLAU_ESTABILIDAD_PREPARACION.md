# Preparación idempotente del modelo local — diagnóstico móvil

## Reproducción del 25 de diciembre de 2026

Tras actualizar desde la base restaurada (#452) al APK generado por #517, el Galaxy S24 Ultra abrió la app con el mismo Gemma E2B seleccionado. Android denegó inicialmente el servicio foreground de WorkManager. Al reanudar en primer plano, se observaron numerosos `ModelDownloadWorker` completados exitosamente, alternando estados de carga y activo del mismo E2B. Pausar la cola desde el control de Salve permitió conservar el modelo activo sin borrar archivos. No hubo error de firma, instalación ni prueba de falta de RAM.

Los estados muestran solicitudes repetidas y reinicialización del motor; no permiten determinar qué interacción histórica encoló cada solicitud.

## Corrección acotada

- Serializar comprobación e inserción de solicitudes opcionales por etiqueta de modelo. Mantener la cadena única de Wi-Fi: diferentes modelos/visión/voz no se ejecutan a la vez. Solo se omite una petición idéntica no terminada; las solicitudes terminadas pueden reintentarse.
- Los trabajos antiguos o no etiquetados no se eliminan. Tras verificar el SHA-256 del archivo, el trabajador puede conservar el **mismo** GGUF si sigue seleccionado, activo, con backend nativo inicializado, respuesta de texto verificada en esta sesión, ruta local y huella local de archivo cargado compatible. No se inventa una nueva respuesta ni se omite una activación necesaria tras cambio de fichero, selección, backend o estado.
- Los cambios explícitos de modelo conservan su verificación y reintento original. Si falta el complemento visual, se solicita con la misma deduplicación.
- Si Android deniega iniciar el servicio foreground, se reintenta de manera acotada (máximo dos reintentos); otros errores se presentan sin bucle.
- No se cambia el catálogo, las preferencias de modelo ni los recuerdos.

Prueba local JUnit del contrato: cuatro casos (deduplicación por destino, uso de evidencia de runtime y fichero, cambios de visión, reintento específico). CI debe comprobar integración Android. La eficacia real se medirá después de actualizar: mantener E2B activo, ejecutar una respuesta y confirmar que no es reinicializado por pedidos repetidos. Los tests JVM no reproducen la autorización de servicios de Android 17.
