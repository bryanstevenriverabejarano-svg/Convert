# Contexto experimental — segunda etapa asociativa (29/12/2026)

## Evidencia del primer ensayo #770
En el S24 Ultra, Gemma E2B activo en Hexagon completó los 4 pares originales:
selecciones JSON válidas 0/4, evidencia incluida 1/4 en ambos brazos, respuestas
exactas 0/4 en ambos. En el caso D respondió una frase correcta ("El examen
de física será en mayo."), que no pasó el evaluador literal. El ensayo no
activó ningún cambio en la conversación habitual.

## Hipótesis y protocolo
Si un índice asociativo ligero recupera una pareja de diálogo por coincidencias
de señales léxicas, E2B puede dedicar su inferencia a interpretar el episodio
en vez de aprender simultáneamente un protocolo JSON. Esto es un brazo
experimental inspirado por recuperación asociativa de episodios y selección
de evidencia, no una simulación biológica ni una demostración de CASCADE o AGI.

Comando explícito: `Probar contexto asociativo` (escrito, en primer plano).
El ensayo #770 original, `Probar contexto experimental`, sigue disponible.

- Control: últimas dos parejas. Variante: una pareja anterior seleccionada
  por los términos de la pregunta y los roles, conservando siempre la última.
- El selector no recibe la salida esperada ni el índice correcto. Normaliza
  acentos, elimina palabras funcionales comunes en español/inglés, pondera
  coincidencias de términos por rareza en el diálogo, prioriza declaraciones
  del usuario frente a respuestas del asistente y usa recencia solo para
  desempatar. Si no hay señales, conserva el control.
- Cuatro casos originales congelados y dos adicionales de sujetos/lengua
  diferentes (no son una muestra independiente ni demuestran generalización).
- Mismo modelo residente y mismo prompt de respuesta en cada brazo, máximo
  12 inferencias. Se alterna el orden; no se añade una llamada de selección.
- Medidas separadas: evidencia incluida, respuesta exacta original, respuesta
  exacta o frase completa pre-registrada, tiempo de inferencia, selección
  local y caracteres. Nunca se acepta por una mera subcadena ni se cambia el
  resultado original por el del juez de frases. Las respuestas inesperadas
  deben revisarse a mano. No se afirma un juez semántico universal.
- Las guardas de #770 siguen intactas: ejecución local, primer plano,
  modelo residente fijo, batería >=20%, RAM disponible >=1 GiB, límite de
  temperatura y estado térmico, parada entre inferencias tras 240 segundos;
  las parejas incompletas no se puntúan.

La selección léxica no resuelve sinónimos, traducción entre idiomas, negación
compleja, atribuciones múltiples ni contradicciones cuando no hay señales
suficientes. No utilizarla para identidad, permisos, acceso a archivos,
herramientas o memoria real. No guarda nada en recuerdos, no introduce
personalidad, no descarga modelos ni cambia la estrategia ordinaria.
Una mejora medida exige repetir en el dispositivo y luego comparar una
muestra independiente de conversación natural y herramientas.
