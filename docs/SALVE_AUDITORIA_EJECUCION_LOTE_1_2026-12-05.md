# Salve: auditoría de ejecución, lote 1

Base de revisión: main en 6f945994bb5428ced56ab2f448d31de947ac3e60. El
inventario de esa revisión cuenta 1.926 entradas y 1.167 archivos anfitriones
de código/configuración en las extensiones Java, Kotlin, Python, C/C++, XML,
Gradle, YAML, shell, PowerShell, PHP y SQL: 143.019 líneas físicas. Se excluyen
los contenidos de submódulos no descargados. El analizador existente de
dependencias separa 48 subsistemas y registra 239 relaciones estáticas entre
ellos. Es cobertura de inventario automatizado, no certificación línea por línea.

## Corregido en este lote

- **Cierre prematuro de una tarea con varias fuentes.** Antes, un borrador podía
  citar una sola de las dos lecturas solicitadas y terminar como exitoso si
  el revisor del modelo decía que sí. El motor usa primero los verificadores
  deterministas ya presentes. Si falta evidencia, intenta reparar la entrega
  hasta dos veces dentro del presupuesto existente. Conserva los recibos y
  el objetivo original. Si no alcanza el criterio, el plan termina parcial
  y el chat presenta el texto como borrador, no como resultado completo.
- **Borradores rechazados fuera de la memoria.** Room solo excluía los
  resultados numéricos rechazados. Ahora conserva en el diario cualquier
  borrador que el verificador haya marcado parcial o no verificado, pero no
  lo promueve a recuerdos ni a la cola de sincronización. Una tarea sin
  verificador conserva el comportamiento anterior. Se añade una regresión
  Room que reabre la base y comprueba la ausencia en memoria y en la cola.
- **Resultado numérico compuesto.** El ejecutor local existente admite dos
  operaciones explícitamente agrupadas entre tres enteros acotados, sin
  introducir un intérprete, herramientas ni permisos nuevos. Por ejemplo:
  «Salve, trabaja en este objetivo: Calcula 18 - (5 * 4)». Un comprobador
  independiente coteja tanto el recibo de cálculo como el número entregado.
  Los planes que no tienen un criterio determinista siguen mostrando
  verificación desconocida; no se equipara leer páginas con probar su verdad.

## Pruebas y alcance

- Prueba del motor real con un diario serializado y fuentes sintéticas:
  corrección de una lectura faltante, fallo honesto cuando no se corrige,
  corrección de un número incorrecto y continuación tras interrupción sin
  volver a consultar la primera fuente. El diario de prueba no es Room.
- 64 pruebas JVM del agente con JUnit y Gson. Tres pruebas del inventario
  de dependencias y tres del contrato de arquitectura. No se ejecutó el
  modelo, la APK ni un Galaxy S24 Ultra físico.
- No cambia el esquema persistente ni amplía la autoridad sobre dispositivos,
  cuentas, archivos o red. Cambios concentrados en una rama.

## Siguientes lotes de auditoría

| Área | Comprobación pendiente antes de darla por auditada |
| --- | --- |
| Conversación e inferencia | Inferencia con varios modelos reales, repetición, tareas nuevas y abstención. |
| Memoria, Room, pCloud y restauración | Repetir recuperación y borrado en un perfil de prueba, incluidos índices y referencias derivadas. |
| Agente, investigación y herramientas | Comparar contenido de fuentes con etiquetas de un evaluador externo; validar Room y cancelación en Android. |
| Red, nodos y conectores | Medir autenticación, revocación y respaldo entre un teléfono y un equipo autorizado; conciliar #424 y #425. |
| Voz, visión, accesibilidad y coche | Medir interrupción, permisos, fallos y reanudación en equipos reales. |
| UI, Vida, avatar, código nativo y distribución | Medir comportamiento y regresiones por superficie, compilar y validar firma y artefactos. |
| Datos, dependencias, servidor y publicación | Revisar fronteras de datos, migraciones y despliegue; confirmar el conjunto de pruebas aplicable. |

Estado de este documento: inventario automático y revisión focalizada de
objetivos verificables. No se declara terminada la auditoría exhaustiva.
