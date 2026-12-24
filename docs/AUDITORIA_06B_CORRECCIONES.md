# Correcciones de auditoría 06B — conversación e integración

Base de esta implementación: contenido de #461 fusionado en main. El diagnóstico original corresponde a e44f7dce0f5321326bc2308448806b9f3d21abec. No se modifican los prompts para aumentar la autonomía ni se concede acceso, credenciales o permisos adicionales.

| Hallazgo | Corrección |
|---|---|
| B01 | La orden exacta de reiniciar contexto requiere propietario verificado, chat visible, nueva autenticación Android y confirmación de alcance en pantalla. El ticket caduca, no admite la salida de un LLM, consume una sola vez y se revoca al cambiar de turno, sesión o cerrar. «Olvida todo» no borra memoria. |
| B02 | Analizador matemático acepta solo entradas válidas, sin propagar excepciones por decimales malformados. |
| B03 | Porcentaje posfijo, límites de cálculo y precisión; evita mostrar cantidades no nulas como cero sin aviso. |
| B04 | Resultado matemático estructurado en caso de conclusión contradictoria; no basta con mencionar la cifra. |
| B05 | Grafo a partir de filas vivas, 40 fuentes recientes con fecha/procedencia; nombres, narrativas y texto privado no se duplican en JSON de proyección. Borrados invalidan archivos derivados. No se restaura grafo remoto obsoleto. Subida condicionada a autorización y recuperación completa, y recibo de cola separado de confirmación por el proveedor. Una proyección remota antigua puede seguir visible mientras no se confirme su actualización. |
| B06 | Agrupaciones temáticas son sugerencias derivadas con fuentes y no hechos; no se insertan síntesis de modelo como recuerdos de alta intensidad. Se conservan recuerdos anteriores y se excluyen etiquetas de consolidación heredadas del perfil personal. |
| B07 | Codificación versionada de texto exacto, lectura del diccionario legado sin inventar colisiones, diario nuevo con AES-GCM y clave de Android Keystore. Las entradas antiguas codificadas se conservan; no se representan como cifradas ni se migran destructivamente. Las nuevas son locales al dispositivo. |
| B08 | Copias defensivas de etiquetas y parámetros de planes. |
| B09 | Descripción de impacto, reversibilidad y aprobación por campos tipados; desconocido y no reversible fallan cerrados; el ejecutor verifica autoridad específica. |
| B10 | El log no registra texto de reflexión, síntesis o excepción sin filtrar. |
| B11 | Espacio desconocido y desbordamiento no autorizan extracción; comprobación del tamaño declarado del ZIP antes de crear staging. |
| B12 | Evaluación nocturna genera recomendaciones locales; no modifica ni revierte código en segundo plano. Los comandos explícitos de propietario verificado dejan borradores pendientes de revisión humana. Se eliminan autofusión del flujo GitHub y ruta CLI histórica; se protege el controlador de autenticación de parches propios. |

Validación local de este árbol: 52 pruebas JVM del núcleo/cálculo/gobernanza/espacio/PR aprobadas; 7 pruebas JVM aisladas de memoria aprobadas (stubs mínimos de Context/SharedPreferences/Room para compilación, no es una prueba de Android); 11 pruebas Python del flujo de PR aprobadas sobre repositorios Git temporales y API simulada. Una sonda de Log aislada con stub de Android comprueba que no aparecen marcadores privados. Los blobs originales de los archivos afectados se cotejaron con el commit remoto base. Git diff --check limpio.

Pendiente: compilación Android completa, autenticación/PIN y ciclo de vida real del S24 Ultra, cifrado con Keystore y restauración en dispositivo, Room y estado remoto de pCloud. La verificación nativa falla cerrada al perder primer plano; comprobar el caso de PIN en el móvil. Los tests del núcleo no constituyen una prueba de estos servicios. No se usaron cuentas, sensores ni datos reales. Este lote no demuestra AGI.
