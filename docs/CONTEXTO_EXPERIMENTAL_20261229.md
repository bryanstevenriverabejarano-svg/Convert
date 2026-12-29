# Salve: ensayo controlado de continuidad contextual (fase 1)

## Motivación

Las capturas del 29/12 muestran saludos que pierden el sentido en preguntas
elípticas y una manzana sin rellenar. En #769, una reproducción JVM aislada
encontró 4/12 frases sociales admitidas, 8/8 peticiones no sociales excluidas y
un relleno ARGB rojo válido de la manzana original (3 trazos, 546 puntos).
No son porcentajes generales del modelo ni inferencias reales.

Este PR no añade listas de frases para reconocer respuestas ni retoca la
personalidad. Implementa un primer experimento con el modelo real para
comparar recuperación contextual por recencia con selección de evidencia
por el modelo. Inspiración: PoS, Context-Agent, TSIM, MemPilot, CASCADE.
No supone que esos resultados se transfieran a Gemma.

## Uso explícito y reversible

Con Salve en primer plano, modelo local activo y dispositivo sin calor ni
presión de memoria, escribir exactamente: **Probar contexto experimental**.
El resultado aparece en el chat. Cuatro casos sintéticos, como máximo doce
inferencias: dos respuestas y hasta una selección por caso. Si alguna
condición de energía/RAM/temperatura o selección de modelo cambia, se detiene
entre inferencias; no puntúa el par incompleto. Mantiene el límite de tiempo
entre inferencias y usa las protecciones existentes del motor para la propia
generación. No cambia el modelo, su backend ni ajustes.

No recupera el historial personal, no lee archivos/recuerdos reales, no llama
herramientas, no solicita la cámara, no escribe memoria autobiográfica ni
cambia la política activa. El informe se presenta en el chat mediante la
misma ruta de entrega del examen. No se ejecuta en segundo plano.

## Comparación

- Control: últimas dos parejas usuario/asistente de cada caso sintético.
  Es un control experimental de recencia con presupuesto fijo; **no** es
  una reproducción integral del prompt de producción de #769.
- Variante: pide a E2B (o al modelo local que Bryan haya seleccionado)
  decidir qué pareja anterior necesita. La salida solo puede indicar un
  ID existente o null; campos extra, IDs inexistentes y prosa se rechazan.
  Mantiene la última pareja; conserva una pareja adicional completa, con
  sus roles y texto literal, en orden temporal.
- La respuesta final de ambos brazos usa el mismo esquema, dos parejas,
  la misma pregunta y modelo. La selección sí cuesta una inferencia adicional
  y consulta más historial: se contabilizan su latencia y caracteres.
- Alternancia del orden base/variante entre casos. Etiqueta esperada fija,
  nunca se introduce como criterio en el prompt del modelo. El juez comprueba
  si se incluyó la referencia correcta y si el dato final coincide exactamente
  (sin aceptar negar la respuesta por coincidencia de subcadena).
- No se activa una variante por una respuesta convincente; un resultado
  incompleto o negativo no autoriza modificar nada.

La muestra es diagnóstica y sintética (objeto, corrección, ficción frente a
hecho, hecho reciente), no un conjunto oculto ni estadísticamente
representativo. La suite JVM usa un modelo falso solo para verificar el
contrato, coste y las protecciones. La prueba física con el E2B sigue pendiente.

## Próxima etapa, después del resultado físico

1. Repetir con E2B; registrar resultados exactos y los fallos.
2. Comparar con E4B solo seleccionándolo por decisión explícita, sin
   cambios automáticos de modelo ni entrenamientos.
3. Probar nuevas situaciones no incluidas en estos cuatro casos y diseñar
   cotejo con el flujo real #769, con 60 pruebas y evaluación independiente.
4. Si hay evidencia de transferencia, incorporar una habilidad procedimental
   de selección de contexto, con versiones y fuentes, utilizando el laboratorio
   existente. No fusionar una política activa que degrade herramientas ni
   permita que una referencia histórica autorice acciones.
5. Extender las referencias a episodios autorizados SQLite/pCloud,
   artefactos y objetivos, con recuperación paginada; el experimento de
   este PR no toca ninguno de ellos.

## Fuentes
- CASCADE: https://pmc.ncbi.nlm.nih.gov/articles/PMC13881620/
- PoS: https://arxiv.org/abs/2610.01415
- Context-Agent: https://aclanthology.org/2026.findings-acl.1472/
- TSIM: https://aclanthology.org/2026.emnlp-main.1550/
- MemPilot: https://arxiv.org/abs/2610.06830
- Evaluación de regresiones: https://arxiv.org/abs/2610.25858

Base #769 cbc65eff7528156d4308ece39ceae803b9cdad1d.
