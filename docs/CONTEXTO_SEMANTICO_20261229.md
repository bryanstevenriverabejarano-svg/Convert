# Contexto semántico experimental — tercera etapa (29/12/2026)

## Resultados anteriores
En el Galaxy S24 Ultra, #770 completó cuatro pares: 0/4 propuestas JSON válidas, 1/4 fuentes incluidas en ambos brazos. #771 comparó seis pares: cobertura de evidencia 1/6 frente a 6/6; respuestas exactas 0/6 frente a 4/6; exactas o frase completa pre-registrada 1/6 frente a 5/6. Estos casos sintéticos no son una medida de conversación general.

Sonda posterior congelada antes de ejecutar el selector #771: nueve casos positivos y un caso sin el dato solicitado. Recencia 1/9; léxico 5/9. Fallos de sinónimo, pregunta en otro idioma, referencia indirecta y ficción frente a realidad. El caso sin dato seleccionó un recuerdo sobre el objeto, pero no contenía el precio: recuperar un tema no autoriza afirmar un hecho. Sonda sin inferencia del modelo.

## Tercer ensayo (opt-in)
Comando escrito `Probar contexto semantico`. Los comandos #770 y #771 permanecen intactos. Seis casos de la sonda anterior: sinónimo, idioma cruzado, referencia indirecta, realidad/ficción, corrección y eco del asistente. Son pruebas dirigidas, no un conjunto independiente del diseño de esta fase.

Comparación pareada: el selector léxico de #771 y un selector híbrido por E5 calibrado. Ambos conservan la última pareja, tienen el mismo límite de dos parejas, mismo prompt de respuesta y mismo modelo local activo. El nuevo rol experimental no pide una explicación técnica de la arquitectura ni inyecta identidad/inventario de herramientas. No se toca ningún rol de conversación normal.

- E5 usa query/passage de su contrato existente, vectores en RAM únicamente. No se abre la tabla de recuerdos, no se usa el índice vectorial privado ni se guardan vectores sintéticos.
- Este ensayo aborda **declaraciones del usuario**: se embebe el texto USER para seleccionar cada pareja y se conserva la pareja completa con roles.
- Una referencia corta explícitamente indirecta puede añadir la última declaración del usuario como pista. No se añaden respuestas anteriores como verdad.
- En la pregunta explícita sobre realidad y no ficción, se excluyen candidatos etiquetados como ficción en los metadatos declarados del ensayo. No se deduce identidad ni veracidad a partir de palabras. El ámbito de la última pareja no se modifica.
- Calibración disponible, umbral y margen heurístico, apoyo pequeño de la señal léxica; ante similitud baja o ambigua el respaldo es léxico o recencia. Se informa la razón. El umbral de calibración no es garantía de relevancia universal.
- Las métricas separan evidencia incluida, exactitud, frases completas pre-registradas, tiempo informado por modelo y selección local. No se puntúan parejas incompletas ni inferencia sin respuesta válida.
- Se reutiliza solo el adaptador E5 ya calibrado. Si falta, no activa carga de memoria, descarga, reindexación o cambio de modelo; informa carencia. La guardia nativa E5 sigue verificando RAM y puede liberar su sesión por presión. Las guardas de primer plano, recursos, cancelación, modelo fijo y 240s entre operaciones siguen activas. Máximo seis pares, doce inferencias; cada caso hasta cuatro textos sintéticos a vectorizar.
- Los metadatos de procedencia, la puntuación y los casos son locales de este experimento: no hay acceso a pCloud, herramientas, archivos o recuerdos personales por el ensayo. La estrategia de chat permanece sin cambios.

25 pruebas JVM enfocadas (incluye las 16 pruebas anteriores) con vectores/modelo simulados, comprobando selección, marcos, roles, límites, cancelación, no uso de datos privados y preservación de la comparación. El resultado semántico real requiere ejecutarlo en el dispositivo.

Después: muestra independiente, incluyendo recuperación sin dato, episodios múltiples, correcciones y conocimiento autogenerado. Evitar extrapolación a AGI o prueba de experiencia subjetiva. La naturalidad de la respuesta es una dimensión distinta del acceso a la fuente; ponerla a prueba con evidencia y herramientas preservadas.
