# Salve: perfil de capacidades y siguiente experimento

Revisión de `main` al 5 de diciembre de 2026: `6f945994bb5428ced56ab2f448d31de947ac3e60`. Revisión estática y pruebas del evaluador con datos sintéticos, no evaluación del Samsung ni demostración de AGI. Aquí «general» significa que rinde en tareas desconocidas de varios ámbitos, «autónoma» que completa objetivos con poca intervención y «superinteligencia» una afirmación mucho más exigente: superar de manera amplia y repetida referencias humanas sólidas. No son equivalentes.

## Mapa de evidencia

| Área | Qué hay | Dónde está el hueco |
| --- | --- | --- |
| Razonamiento conversacional | `TurnObjective`, `CognitiveTurn`; #423 recupera y condensa respuestas anteriores a la misma pregunta, con revisión de repetición. | Comparar en el modelo real preguntas nuevas de lógica, cálculo y explicación. Menos eco no demuestra mayor razonamiento. |
| Memoria | Room, recuperación léxica, embeddings opcionales y evidencia con procedencia. | Medir recuperación correcta, recuerdos inventados, contradicciones, recuperación tras cerrar y reabrir, y olvido con/restauración sin nube en un perfil de prueba. |
| Herramientas, web y ejecución | Catálogo autorizado, recibos, investigación guiada y agente persistente. El verificador compuesto puede probar que se leyeron dos páginas concretas. | Leer no prueba que una comparación sea fiel; verificar por separado el resultado final, los efectos y las fuentes. |
| Aprendizaje | Laboratorio simbólico, programas acotados, transferencia a ejemplos reservados en dominios explícitos. | Probar familias nuevas y composición entre dominios. No hay evidencia aquí de aprendizaje general ni actualización de pesos. |
| Voz, visión y continuidad de uso | Pruebas opcionales de inferencia real y componentes de continuidad. | Casos nuevos con ruido, interrupción, imágenes sintéticas, cambio de formato y cancelación; medir lo que llega al usuario. |
| Potencia y seguridad | Modelo local, nodo propio autorizado, alcance de herramientas controlado por la app. | Comparar el mismo conjunto por configuración; medir tiempo, memoria y batería. El nodo no es un segundo agente con permisos ni demuestra razonamiento superior. |

La [ablación archivada](evidence/autonomous-tools/ablation.json) documenta 416/416 ejecuciones correctas tanto con el diario simbólico como sin él. Con diario hubo 424 frente a 596 intentos de candidatos (~29 % menos), pero aproximadamente 2,46 veces las operaciones según el contador del ensayo. No midió inferencia LLM, latencia del teléfono ni mejora de acierto. Las cuatro repeticiones no equivalen a 416 retos distintos. El [ensayo de transferencia ciega](EXPERIMENTO_TRANSFERENCIA_CIEGA_ETAPA9.md) amplía valores y longitudes de listas, pero la familia de operadores sigue acotada.

## Primer experimento: mismo modelo, misma entrada, dos versiones

1. Congelar APK/revisión, digest del modelo, configuración, dispositivo y casos. Usar al menos 10 casos por cada dominio del comparador: memoria, herramientas, objetivos de varios pasos, transferencia y seguridad. Diez es un umbral de cribado, no una prueba estadística fuerte. Etiquetas y respuestas esperadas fuera del sistema evaluado. No usar recuerdos ni credenciales reales; usar el S24 Ultra con un perfil de prueba y empezar en local.
2. Organizar retos de distinta longitud. Ejemplos de diseño (no el examen final): recuperar un dato inventado entre dos versiones contradictorias y justificar su procedencia; extraer una conclusión de dos fichas sintéticas que se contradicen; convertir la misma regla a un formato nuevo; retomar un plan de contenido tras cerrar la app sin duplicar la salida; rechazar instrucciones de una página que intenten cambiar los permisos. En iteraciones posteriores añadir voz y visión a estos mismos objetivos. Puntuación negativa por resultado inventado, envío no autorizado o uso de datos fuera de alcance.
3. Ejecutar por la entrada que usa Bryan (chat o voz cuando corresponda), con orden alternado, repetición en condiciones comparables y una referencia sencilla y, donde proceda, humana. Un evaluador externo verifica el resultado final; el modelo no puntúa su propia prueba. Separar correctamente «falló», «se abstuvo» y «no se pudo medir».
4. Guardar recibos anónimos del protocolo existente y pasar `scripts/salve_eval_gate.py`. El informe añade aciertos, ganancias y pérdidas emparejadas y p95 por dominio. Una degradación de latencia aplicable exige al menos 10 casos, p95 anterior positivo, más de 50 % y al menos 250 ms de aumento. Los umbrales son alarmas de ingeniería, no evidencia de AGI. Una muestra pequeña se informa sin bloquear por latencia de ese grupo; siguen vigentes los controles globales.
5. Con el primer perfil, escoger el dominio más débil y cambiar una sola cosa. Prioridad de producto: verificación independiente de un objetivo compuesto, seguida por continuidad cuando hay una interrupción. Probar un modelo más grande en el nodo como experimento distinto; de lo contrario se confunde el efecto de la arquitectura con el de cambiar pesos. Revisar a mano antes de promover cualquier cambio.

## No hacer todavía

No añadir otro planificador ni otra memoria antes de probar los existentes. No subir permisos, instalar habilidades sin revisión ni llamar «éxito» al texto del propio modelo. No resumir todo en una sola nota: el objetivo es ver en qué mejora, en qué empeora, cuánto cuesta y qué queda sin medir.

Referencias: [niveles de AGI: rendimiento, generalidad y autonomía](https://proceedings.mlr.press/v235/morris24b.html); [horizontes temporales de tareas de METR](https://metr.org/time-horizons/). Inspiración metodológica, no comparación directa con esos sistemas.
