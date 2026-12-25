# Laboratorio de deducción verificable (experimento de Nouclau)

## Motivación

Pruebas manuales en el APK restaurado al PR #452, con Gemma E2B activo, detectaron resultados correctos acompañados de explicaciones inconsistentes y una inferencia inválida de existencia. En tres ensayos emparejados de cálculo, las siete estrategias obtuvieron 1/3 cada una; el laboratorio conservó la estrategia sin pista. Estos resultados no prueban una mejora del LLM.

## Experimento nuevo

La orden explícita `compara tus estrategias de deducción` activa una nueva familia de problemas sintéticos. Se generan premisas cuantificadas sobre tres grupos; la conclusión se clasifica como necesariamente verdadera, necesariamente falsa o indeterminada, enumerando las posibles ocupaciones de las ocho regiones del universo de conjuntos. Los grupos pueden estar vacíos; las premisas inconsistentes se descartan. El modelo recibe el problema y los tres códigos, **nunca** la respuesta del oráculo. Se reutilizan las siete estrategias del laboratorio actual, sin incorporar respuestas prefabricadas a la conversación.

Cada bloque de seis problemas tiene tres casos de selección y tres de validación distintos. La estrategia que gana en selección es fija: si falla en validación o no recupera algún fallo del control, vuelve a la estrategia base. Las últimas doce rondas permiten retener el bloque completo mientras se investiga el siguiente. Los otros dominios y las evidencias ya almacenadas no cambian de formato ni de significado.

Una pista solo se recupera para la familia de deducción si hay evidencia suficiente y el motor local coincide. El experimento no modifica los pesos de Gemma, no concede nuevos permisos, no guarda el texto de los ejemplos y no demuestra conciencia ni inteligencia general.

## Validación

- Pruebas unitarias del oráculo: cuantificadores, conjuntos vacíos, contradicción, diversidad y equilibrio de 90 problemas sintéticos.
- Pruebas del laboratorio: separación selección/validación, rechazo de alternativas elegidas tras ver la validación y aislamiento por familia.
- Pendiente de Android CI y de comparación real de Gemma E2B en el móvil con variantes conversacionales distintas de los experimentos internos.
- No fusionar por acertar un corpus sintético. Medir regresiones, memoria, latencia, precisión e incertidumbre antes de adoptar cambios adicionales.

Inspiración: CASCADE (https://www.nature.com/articles/s42256-026-01350-5), MemEvolve (https://proceedings.mlr.press/v306/zhang26fa.html) y las limitaciones de aprendizaje continuo en https://arxiv.org/abs/2610.25858.
