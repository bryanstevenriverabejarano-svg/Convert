# Investigación web con contexto GGUF extendido

## Reproducción en el Galaxy

Al solicitar una investigación pública sobre la Luna con Gemma E2B activo, el proceso Android terminó con `IllegalArgumentException` en `PublicResearchCoordinator.<init>` (línea 144) al abrir la ruta de conversación de `ResearchDesk`. El contexto GGUF extendido entrega un presupuesto de 12.000 caracteres, mientras el protocolo de investigación solo admitía 2.000–10.500. La búsqueda no llegó a completarse; no se atribuyen fuentes ni resultados al modelo.

## Corrección

El coordinador adapta el presupuesto de cualquier llamador al máximo ya evaluado de 10.500 caracteres. Conserva los presupuestos más bajos válidos en lugar de agrandarlos. Si no alcanza el mínimo, devuelve BUDGET_EXHAUSTED (o CANCELLED si se canceló) sin búsquedas ni inferencia. Se mantiene la comprobación de proveedor, formato, fuentes, permisos, privacidad, cancelación y presupuestos internos. No se toca el contexto general del modelo.

## Pruebas

- Contrato puro de presupuesto: JUnit local, 3 pruebas.
- Regresión del coordinador para el presupuesto real de GGUF EXTENDED (12.000), rutas directa y guiada; los prompts nunca deben superar el límite de investigación, y la respuesta con fuente debe completarse con fixtures simulados.
- Presupuesto insuficiente: cero lectura web, cero inferencia y diagnóstico explícito; cancelación respetada.
- CI Android y posterior prueba física del mismo enunciado aún pendientes. La corrección no demuestra por sí sola que Salve investigue correctamente en cualquier tema.
