# Experimento de atribución de experiencias (2026-12-28)

**Hipótesis:** una evaluación humana de un resultado no debe modificar la
confianza, la estadística o la promoción de otras habilidades pendientes sin
evidencia de que también fueron evaluadas.

## Contexto científico y alcance

- [CASCADE, Huang et al., Nature Machine Intelligence, 16 dic. 2026](https://doi.org/10.1038/s42256-026-01350-5)
  ([texto publicado](https://pmc.ncbi.nlm.nih.gov/articles/PMC13881620/)):
  acumular y reutilizar procedimientos evaluados y reflexionar sobre sus
  resultados. Su transferencia en SciSkillBench no demuestra transferencia
  equivalente a Gemma ni a tareas arbitrarias de Salve.
- [MemEvolve, Zhang et al., ICML 2026](https://proceedings.mlr.press/v306/zhang26fa.html):
  contempla adaptar cómo se codifica, almacena, recupera y gestiona la
  experiencia, no sólo almacenar más.
- [Horner et al., Nature Communications 2015](https://pmc.ncbi.nlm.nih.gov/articles/PMC4506995/):
  evidencia de recuperación asociativa de elementos de episodios humanos.
  Es una inspiración, no una prueba de equivalencia entre cerebro y software:
  asociaciones entre resultados no deben convertirse en afirmaciones ciertas.
- [When Do Memories Break?, EMNLP 2026](https://aclanthology.org/2026.emnlp-main.1042/):
  separar fallos en extracción, actualización, recuperación y uso. Este cambio
  corrige la entrada de evidencia al laboratorio, no la recuperación global.

La auditoría del árbol `87586cbe6750e7c918469036b8cf53bd6b2a63cb` ya encontró
`MemoryStrategyExperiment`, `EpisodeInventory`, `BlindSkillTransferExperiment`
y `InductiveSkillLab`. No reinstala ni duplica esas experiencias.

## Intervención y evaluación

En `SkillLab.observe`, antes se aplicaba una reacción humana a **todos** los
experimentos pendientes. La reacción «Me gusta el dibujo» daba éxito tanto
a dibujar como a responder, aun sin verificador de la respuesta. Incluso una
evaluación positiva de un dibujo podía borrar el fallo visual independiente
o promover una variante de respuesta que no había demostrado utilidad.

Ahora se elige como máximo un destinatario reciente. Si se nombra un
artefacto conocido, sólo se considera esa habilidad; una reacción genérica
con varios resultados, dos referencias de tipo distinto, una cita explícita
o un supuesto reconocido queda sin atribución humana. Las otras habilidades
conservan únicamente su resultado y fuente independientes, cuando existen.
`hasPendingFeedback` comparte exactamente la regla, de modo que el
coordinador tampoco confirma un elogio ambiguo al resto de la conversación.
La ampliación léxica se limita al evaluador del laboratorio; el método
público heredado que consume `LessonBook` permanece idéntico.

Prueba A/B local: mismas 24 pruebas JUnit, mismos archivos de dependencias del
commit base, JDK 21 y almacenes sintéticos, sólo cambiando `SkillLab.java`
y `ConversationSkillCoordinator.java`.

| Versión | Pruebas aprobadas | Fallos |
|---|---:|---:|
| Base (sin cambio) | 13/24 | 11 |
| Candidato | 24/24 | 0 |

Preserva el comportamiento existente de promoción legítima y reversión,
expiración, respuesta individual y recepción real; mide además reutilización
de la regla con otras etiquetas, orden inverso de eventos y persistencia de
la procedencia en almacenamiento sintético recargado. Una prueba verifica
que tres elogios de dibujo no promocionan un candidato de respuesta sin
evaluación propia. Otra atraviesa el coordinador de turnos real.

## Límites

Es una regla conservadora en español, no un clasificador semántico universal:
otras formas de ficción o ambigüedad no necesariamente se detectan. Con
varios objetivos y reacción genérica, puede descartar una evaluación válida
pero indeterminada; es preferible no aprender una causalidad inventada.
La generalización medida es léxica y entre tres habilidades, no una prueba
ciega de capacidad del modelo ni de transferencia abierta. No se toca el
esquema, recuerdos históricos, pCloud, identidad ni pesos; tampoco se
modifica la autorización existente. El resultado evidencia únicamente una
mejor atribución en el controlador Java; falta evaluar el flujo Android en
dispositivo y la calidad de conversación a largo plazo.
