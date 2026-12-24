# Auditoría 05: correcciones de voz, percepción y cuerpo
Base: main 8385becf, PR #459 integrado. Informe de auditoría fijado a e44f7dc. No equivale a AGI ni a validación física.

| ID | Cambio y alcance |
|---|---|
| E01 | Retira autenticación y alta facial legacy (incluida la ruta de sueño); una foto no concede identidad. Conserva Android como autoridad; no modifica registros antiguos en disco. |
| E02 | Una interrupción pendiente sólo se entrega tras liberar captura, con generación revocable y entrega única; no abre ASR hasta liberar el micrófono. |
| E03 | Usa dispositivo de comunicación seleccionado; altavoz/ruta desconocida mantiene botón de interrupción, verifica cambios y restaura configuración anterior. Agrupa frames PCM completos y solicita foco con el mismo uso que el TTS. |
| E04 | Transcripción estructurada estricta: texto libre/duplicado/largo no pasa a motor; tono no se añade como evidencia, ni a diagnóstico. Si no se logra transcribir, usa dictado Android. |
| E05 | Captura acústica explícita aislada del micrófono de la conversación, permiso, generación, identidad y cancelación; no empieza como fallback de consulta musical. La interpretación es hipótesis. |
| E06 | Lectura efímera, local, dueño verificado y ventana exacta; excluye campos editables, no escribe historial ni overlay ni abre última app por su cuenta. |
| E07 | Métricas de formato cerrado, categorías y eventos acotados, sin tono; cola y tareas limitadas. Un fragmento ASR se marca distinto de un turno completado. |
| E08 | Límite del transcript total, cancelación de batch, entrega revocable, cortes Unicode seguros. Los plazos de sesión existentes se mantienen. |
| E09 | Verifica hash y tamaño de voz al cargar; prepara assets antes de sustituir directorio; describe acento español del motor actual. No sustituye por modelo latino sin licencia/calidad probadas; queda selección de voz local y fallback Android. |
| E10 | La frase fija el grupo, se rechazan lecturas imposibles/caducadas y no se infiere quietud humana por una sola medición. |
| E11 | Cajas finitas y acotadas al leer/restaurar, escalas alternativas explícitas; relaciones 2D son estimaciones, máscara limitada y validada. |
| E12 | Ventana flotante opt-in, sólo estado técnico, callbacks por generación, sin reabrir búsquedas antiguas ni persistir la consulta anterior. Límites de JSON y consulta. |
| E13 | Deshabilita lectura remota legacy de ubicación sin autorización específica; archivos de Salventes validados íntegros antes de importar, acotados por tamaño/memorias/IDs, no crea nuevos permisos. Conserva atomicidad por perfil existente. |
| E14 | Preguntas no habilitan cambios de voz/activación; ayuda para configurar asistente separada de abrir ajustes. Palabra de activación no autentica. |

213 pruebas JVM locales superadas (197 base de auditoría + nuevas regresiones + pruebas de Salventes). No se relajan comprobaciones: se actualizan respuestas esperadas de contratos corregidos (tono, privacidad, escala explícita). Android CI y examen físico de micrófono/acento, S24 Ultra, cámara y pCloud pendientes. Pruebas necesarias en teléfono: altavoz (interrupción manual), auriculares activos, cambio de ruta, cierre de sesión, ruido/silencio, permiso revocado, reproducción desde modelo validado. No se crea audio ni se toca hardware real en esta entrega.
