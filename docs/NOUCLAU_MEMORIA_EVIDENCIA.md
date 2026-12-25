# Memoria verificable: separar exportación, consolidación y evidencia

## Problemas observados en un dispositivo real

- Una orden manual de consolidación se aceptó en chat pero el trabajo devolvió
  éxito sin procesar episodios; el diario no avanzó.
- Una petición de investigación dejó de cerrar la app tras #519, pero la
  inferencia esperó casi 40 segundos detrás del trabajador de exportación
  del grafo. El resumen automático del diario usaba el motor conversacional.
- El mapa cognitivo mostraba objeciones sin vincular sus recuerdos de origen,
  y no recuperaba referencias antiguas de preguntas, pensamientos o revisiones.

## Cambios

- La exportación del grafo es determinista: conserva las relaciones visuales
  registradas, etiqueta las conexiones cronológicas como tales y no llama al
  modelo ni añade resúmenes narrativos no solicitados. Los eventos antiguos no
  se borran. Las creencias se consolidan en la ruta local existente.
- Una petición explícita de sueño aplazada por otra tarea, conversación o
  falta transitoria de recursos se reintenta de forma acotada (cuatro reintentos
  con espera incremental). La pausa, carga requerida y puerta de inferencia
  se respetan. Solo se declara avance si progresó el diario; si no hay más
  episodios, se informa como tal. Los resultados no contienen texto privado.
- El mapa cognitivo enlaza referencias documentadas con su función: apoyo,
  evidencia en contra, revisión, pregunta y pensamiento. Recupera los
  episodios citados aunque sean antiguos; ignora referencias inválidas o
  borradas y no inventa enlaces por coincidencia superficial.

## Verificación y límites

Pruebas JVM locales del mapa y de admisión de sueño: 11 aprobadas, datos
sintéticos separados de la memoria real. CI Android y contratos de arquitectura
deben pasar antes de fusionar. Después probar en el dispositivo una petición
manual de sueño en carga y la investigación pública con el modelo disponible.
No se afirma que estas correcciones creen creencias correctas ni que mejoren
el razonamiento general sin una comparación independiente de resultados.
