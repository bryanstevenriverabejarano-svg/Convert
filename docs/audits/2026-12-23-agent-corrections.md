# Correcciones de la auditoría del agente (parte 01)

Base auditada: e44f7dce0f5321326bc2308448806b9f3d21abec.

| Hallazgo | Corrección verificable |
| --- | --- |
| A1 revisión confundida con comprobación | AgentRun conserva estados operativos pero distingue explícitamente resultados sin verificación; RoomAgentStore solo incorpora al índice general y outbox resultados de contratos independientemente comprobados. Los borradores y resultados abiertos siguen en el diario. |
| A2 acceso al diario por voz/canal de planes | SensitiveRequest, IdentityDesk, AgentRuntime y AgentPlansActivity aplican la identidad ya existente antes de acceso, creación, reanudación, configuración o exportación. La pausa y cancelación no requieren lectura privada. Se conserva la política de dispositivo sin biometría de SessionIdentity. |
| A3 consulta pública con objetivo íntegro, inferencia de fondo | AgentPolicy requiere consulta pública explícita (busca en internet: tema), clase pública o URL literal sin consulta; AndroidAgentTools transmite solo ese fragmento. Se rechazan marcadores privados comunes; no es un detector de toda información personal. Runtime de planes e investigación invocan generateLocalResult, no el enrutador remoto. |
| A4 recibo de lectura obsoleto | AgentMultiStepVerifier prioriza última lectura completa atribuible sin que un error anterior la oculte. Contratos literales de 2 a 6 URLs exigen recibos únicos en orden solicitado. Comparar/sintetizar sigue sin verificación semántica general. |
| A5 JSON ambiguo | Parser estricto de GoalAutonomy extraído a StrictJson y reutilizado en decisiones y revisión. Rechaza duplicados, contenido extra, tamaño/profundidad. |
| A6 recuperación parcial y límites | AgentDao admite PARTIAL; una sola continuación explícita, con presupuesto propio 8 herramientas/12 inferencias, contadores acumulados, recibos útiles y permisos originales. No se repiten llamadas útiles. No hay reinicio indefinido. |
| Coordinación | BackgroundWorkGate arbitra entre los runtimes existentes de planes, investigación y ciclo de objetivos; preferencias de conversación, pausa persistida y Room conservan autoridad. No inicia una segunda cola ni promete interrupción inmediata de inferencia nativa. |

No se eliminan recuerdos antiguos ni se cambia el acceso a pCloud; la revisión de recuerdos heredados, aprendizaje procedimental y el análisis de inferencia real quedan para sus partes de auditoría. Los planes previos conservan registros y autorizaciones existentes, salvo nueva restricción de búsqueda pública. La verificación de una lectura acredita que se leyó una fuente, no su verdad. Aún no hay verificador de semántica abierta, AGI ni entrenamiento de pesos.

Pruebas: 153 pruebas JVM focalizadas, compiladas con ECJ Java 17 y JUnit 4.13.2; nuevas pruebas de regresión de contratos, JSON, privacidad, etapas, concurrencia y recibos. Room y pantalla tienen pruebas adicionales pendientes del CI Android; no probado en teléfono físico.

Ejemplo de evaluación futura (sin incorporar reglas de menú al agente): tarea semanal con entradas inéditas, una edición de martes, interrupción y restablecimiento. Comparar mismo modelo sin herramientas vs agente vs memoria/experiencia, comprobar cambios, fuentes, cantidades y preservación de días no modificados con un oráculo externo. No usar autoevaluación para afirmar inteligencia general.
