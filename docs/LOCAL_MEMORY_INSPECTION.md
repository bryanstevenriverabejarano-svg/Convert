# Consulta privada de recuerdos locales

## Defecto observado en el teléfono

Una consulta explícita a los recuerdos duraderos llegó a la ruta de investigación pública porque el reconocedor de investigación acepta el verbo «busca» sin respetar el ámbito. Además, la interfaz ordinaria enviaba el mensaje bruto al diario de sincronización, incluso si se pedía no guardarlo.

## Contrato de esta ruta

- «Busca en tus recuerdos duraderos…» y variantes equivalentes, o «¿Recuerdas…? Responde solo de memoria local», entran en una ruta explícita antes de los analizadores de herramientas, investigación, escritura, grafo y diario cloud.
- Verificación de propietario en el despacho y nuevamente antes y después de la lectura; sin prueba vigente no se consulta ni se publica la memoria privada.
- Usa el buscador léxico Room existente con límites de candidatos y recuperación iterativa; sin preparar embeddings, sin grafo, sin consultar pCloud ni programar trabajo cloud, sin modelo conversacional.
- Muestra hasta tres candidatos realmente recuperados, con ID de fuente, naturaleza, almacenamiento y fecha de registro. Un resumen o fragmento no es el diálogo original; un autor no verificado sigue sin estar verificado. La fecha es la del registro, no una prueba del momento vivido.
- Una coincidencia parcial no confirma el tema completo. Una respuesta vacía o fallo tampoco confirma que no exista el recuerdo. El mapa guiado sigue siendo el camino para filtrar exhaustivamente por fecha y recorrer todas las coincidencias.
- No se añade una memoria, entrada de diario de sincronización ni checkpoint conversacional con la petición o respuesta; la interfaz muestra el resultado privado. Solo se registra estado y cantidad de fuentes en la traza técnica. La síntesis de voz mantiene el requisito de voz offline para una respuesta privada.
- El comando ordinario de recuperación de pCloud y las búsquedas web explícitas conservan sus rutas. Una pregunta casual «¿Recuerdas…?» sin acotación local conserva la conversación normal.

## Validación

10 pruebas JVM Java 8 locales con la clase de recuperación sin cambios (hash de archivo verificado contra la base). Se cubren las dos frases observadas, variantes, búsqueda pública, autorización revocada, lectura no disponible, resultado vacío y citas reales/candidatas. Se añaden cuatro comprobaciones de integración de fuente contra los puntos reales Android y el enrutador de investigación, pendientes de CI. No se consultaron memorias reales, no se cambió la cuenta pCloud y no se probó físicamente el APK en este cambio.
