# Correcciones de auditoría 03: memoria, identidad, aprendizaje, pCloud

Base original auditada e44f7dce0f5321326bc2308448806b9f3d21abec; cambios sobre main 93e4349.
Revisadas las clases existentes y sus llamadores: CloudSyncManager, CloudMemoryImporter,
RecuerdoDao, MemoriaEmocional, MindRuntime, SessionIdentity, IdentityManager, IdentityDesk,
ConversationMemoryGrounding, MemoryProfileFact, MemoryForgetRequest, MemoryVectorStore,
SkillLab, SelfModelJournal, ChessExperience, PCloudProvider, PCloudOAuth, CloudAutoSync.
Se reutilizan los recibos de Room, la cola de sincronización, el Keystore y los laboratorios
existentes. MemoryRevocationQueue es una cola local cifrada de limpieza, en la tabla de
revisiones existente; no crea otras credenciales de nube, no envía texto de borrado fuera
del dispositivo.

- C1: ventanas de revisión de más reciente a más antigua; se descargan todas las entradas
  empatadas antes de exponer perfiles, aplicando borrados primero. Un fallo o manifiesto
  inválido impide exponer revisiones antiguas nuevas. Recibos de revocación cifrados se
  guardan en la misma transacción; se intenta de nuevo incluso al indexar localmente.
  Conservación de IDs derivados hasta que su diario reconcilie. Los registros locales
  no afectados siguen disponibles.
- C2: declaración de usuario explícita para inferencia personal; síntesis e información
  externa no ganan autoridad por etiqueta. Candidatos semánticos no autentican biografía.
- C3: contexto incompleto se expresa como parcial; reloj por consulta; no confundir
  nube incompleta con vacío.
- C4: olvido exacto y confirmación de la sesión, sin coincidencia por palabra genérica.
  Preferencias negativas diferenciadas y tombstones históricos respetados.
- C5: duración monótona, ninguna autorización restaurada de reloj de pared, generaciones
  de sesión para callbacks y privacidad de voz y texto; verificación privada también al
  confirmar el borrado. Un fallo de biometría no equivale a no tenerla configurada.
- C6: vectores finitos, normalización, formato SVX2 derivado con huella de contenido,
  ranking acotado y cursor incremental para la ventana reciente. Se conserva el historial
  completo de Room/FTS; el índice se reconstruye al cambiar de formato o encoder.
- C7: escritura atómica antes de aceptar resultados y rollback si falla, una valoración
  no cuenta dos veces; control contemporáneo alternado con mismo contexto/verificador.
  La comparación es observacional, no demuestra transferencia ni es un oráculo idéntico
  para tareas libres; ReasoningLab conserva sus pares con oráculo. Se separan backend,
  contexto y revisión de app en la clave del ensayo.
- C8: validación de replays, cuarentena de filas corruptas/conflictos de ID, fecha límite,
  evidencia procedente de partidas distintas. No se afirma mejora Elo ni generalización.
- C9: autorización fijada al usuario pCloud comprobado, recibos por cuenta, cancelación
  de operaciones al pausar, opt-in explícito, eventos inmutables por SHA-256. Antes de
  sobrescribir un respaldo mutable se comprueba la revisión remota; ante conflicto
  se preservan ambas copias. OAuth acotado y metadata JSON limitada. El API de pCloud
  no proporciona transacción CAS en este flujo: una carrera externa entre verificar
  y subir sigue siendo posible. No hay migración automática entre cuentas ni paginación
  nueva; índices demasiado grandes se rechazan con diagnóstico. Una revisión ilegible
  requiere reconciliación, no se declara completa.
- C10: manifiesto de citas por fecha, procedencia y SHA-256 de contenido; mapear sólo
  coincidencia única, verificar digest original antes de remapear, y rechazar un respaldo
  legado con citas sin huella. No se adivina la correspondencia de IDs.

Validación: 175 tests JVM en 21 clases (dependencias de Room simuladas, sin Android real).
Se conservaron pruebas previas. En CI se solicitarán compilación y tests Android ARM64.
No se comprobó la cuenta real pCloud, Android Keystore/Room real ni el S24 Ultra. El
cambio de protocolo requiere ensayo con dos instalaciones y cuenta de prueba; no afirmar
transferencia general ni cambios de pesos. Se recomienda probar primero una copia.
