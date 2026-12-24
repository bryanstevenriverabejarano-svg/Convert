# Correcciones auditoría 06A: conversación e integración

Base: b9d57b4ba526e488b04964f349ada2905a351e3e. Auditoría en snapshot e44f7dce0f5321326bc2308448806b9f3d21abec. No se modifican pesos ni selección E4B/E2B.

| ID | Cambio y alcance |
|---|---|
| F06-01 | Historial de propietario separado del contexto efímero invitado; sólo verificación de Android vigente abre el propietario. Cambio de generación revoca el contexto previo, foto, propuestas y foco. No se importa el checkpoint histórico de autor desconocido; se conserva en disco y no se borra memoria a largo plazo. Invitados disponen de chat local sin herramientas, sin acceso a planes y recuerdos. Las voces sin verificación no reciben historia privada. |
| F06-02 | Contabilización del contenido normalizado y corte seguro UTF-16. |
| F06-03 | Borrado con epoch, rechazo de instancias y snapshots obsoletos, cola acotada con coalescencia, timeout y aviso de durabilidad; nuevo chat invalida estados transitorios. |
| F06-04 | Negación antes de opción, respuesta ambigua no elige, tarea sustituida o caducada según relevancia, oferta reciente. |
| F06-05 | Intención explícita y payload original, no persistencia por una mención o declaración de aprendizaje. |
| F06-06 | Inicio/fin de ficción explícitos y estado acotado, flujo narrativo de texto antes de rutas operativas. La ficción no lanza herramientas de dispositivo. |
| F06-07 | Borrador acotado y reinicio/invalidez de voz; número de partes completadas y resultado PARTIAL sin almacenamiento como cuento completo. |
| F06-08 | Revisión de texto en una pasada con catálogo vacío y recibos originales; rechazo de intento de tool, auditoría de resultado aceptado y estado parcial de evidencia. |
| F06-09 | Política lingüística unificada con negación y conservación de código/citas. |
| F06-10 | No eliminar frases por similitud aproximada; preservación de código, cita, negación y puntos de código. |
| F06-11 | Puntuación léxica determinista, desconocido sin confianza. Se desactiva la antigua persistencia automática basada sólo en score. No se atribuye comprensión semántica. |
| F06-12 | Último artefacto reconocido sólo ante referencia explícita; código revisado sigue sin compilación. Solicitud actual explícita para la ruta remota y no exportar historial de código. |
| F06-13 | Diario retiene activos; rechaza sobrescritura vieja, métricas tipadas sin texto y control de turno de habilidades. |
| F06-14 | Corrección compuesta y negación de ubicación invalidan dato obsoleto; ubicación declarada no equivale a GPS. |

## Validación y límites

- 141 tests JUnit JVM en 29 clases, ejecución conjunta; se usó un stub mínimo de la firma Android Context para el reconocedor, sin simular comportamiento Android. Las regresiones de las siete sondas originales se cubren por tests sintéticos. No equivalen a ejecución en Android.
- Tests nuevos de privacidad de historial (cambio de principal y referencias antiguas), resultado parcial en varias partes y rechazo de tool durante revisión.
- Pendientes: Android/CI y verificación real en S24 Ultra (Gemma, voz, transición biométrica, pantalla de chat y persistencia). No se valida cifrado aplicativo del diario/checkpoint ni eliminación forense; el fichero permanece binario privado del sistema. El epoch coordina instancias en un proceso, no procesos externos. El diario de ejecución mantiene escritura síncrona acotada por durabilidad, sin cola asíncrona consolidada. El estado de revisión textual no acredita compilación externa, que requiere autorización/entorno aislado. No se migran datos antiguos sin identidad verificable.
