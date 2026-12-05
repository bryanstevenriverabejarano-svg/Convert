# Auditoría focalizada: conectividad distribuida de Salve (5 diciembre 2026)

Base inspeccionada: `d6678e2505544abc4b8c397ce8f207d165779b89`.
No es una auditoría exhaustiva de las 2.170 entradas del árbol ni una prueba física.

## Inventario y diagnóstico
- Motor local: política Dolphin 8B → 3B → Gemma E2B, alternativa E4B; memoria Room e índice E5 opcional. El cómputo por tareas no suma automáticamente RAM o GPU.
- La ruta de nodos autorizados ya existe: `ComputeNodeStore.loadActive`, `ComputeRouter.generate`, `ComputeHttpTransport.route`, `MutualTls.client` y `ComputeNodesDialog`. Reutilizarla sin añadir descubrimiento ni ampliar permisos.
- La conexión a la misma Wi-Fi no establece identidad ni autoriza datos o acciones. Las ondas transmiten paquetes; el software reside y se ejecuta en hardware instalado voluntariamente.
- `SatelliteGate.onStart`, `SatelliteAutoJoin.startIfPending`, `SatelliteWorker.doWork` y `SatelliteLink.serveOnce` combinaban asociación por anuncios no autenticados, oferta de capacidades sensible y trabajo periódico. El cliente no aportaba la autorización que exigía el servidor; la oferta de sensores podía devolver ubicación previamente disponible. No es una base segura para expansión.
- `DistributedCompute.generate` tenía un camino alternativo a satélites después del enrutador, fuera de la validación normal de roles/tamaño. Se elimina; el respaldo es estrictamente local.
- `ComputeHttpTransport.route` no debe tratar un fallo al descifrar el almacén de perfiles como si no existiera perfil. Ahora devuelve error y no intenta una conexión legacy en ese caso. También comprueba el límite del prompt una vez añadida la cabecera de identidad del motor, antes de transmitirlo.
- Se suspenden rutas de satélite en el servidor y en la copia empaquetada del script; los nodos autorizados normales conservan /v1/health y /v1/generate. Las preferencias experimentales no se transfieren por backup.

## Próximos objetivos (no implementados aquí)
Cómputo de inferencia en equipos expresamente inscritos; interfaces oficiales para hogar y TV, permisos específicos por dispositivo y recepción de resultados de texto. Las identidades, claves, datos y autorizaciones deben permanecer separados; cualquier integración nueva se evalúa antes de habilitarla. La inferencia remota debe ser opcional, transparente y revocable, con trazas sin prompts ni secretos. No se contemplan autorreplicación, instalación automática, persistencia encubierta, escaneo genérico ni ejecución de comandos remotos.

## Validación
Pruebas Python: 13/13, incluido HTTPS con certificados reales y backend simulado. Contratos JVM: enrutamiento, emparejamiento, estado y constelación; se ejecutaron con JDK 21 usando -source 11 -target 11 porque este entorno no soporta --release 11. XML de backup válido. No se afirma compilación APK ni inferencia real en Android. La suspensión de satélites es una decisión deliberada de seguridad; no se elimina la memoria, identidad ni configuración de nodos autorizados del usuario. Los nodos ya instalados siguen necesitando actualizarse. 
