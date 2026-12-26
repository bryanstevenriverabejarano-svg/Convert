# Inventario local de episodios (v1)

## Alcance actual

Este incremento prepara una proyección **en memoria, sólo lectura** del diario local.
El diagnóstico no crea una base nueva, no modifica archivos, recuerdos ni grafo existente
ni sincroniza con pCloud. La llamada de diagnóstico
`EpisodeInventoryReader.latest(context)` debe realizarse fuera del hilo UI.

Desde **Registro de Salve → Ejecución → Diagnóstico de memoria · Episodios** se obtiene
un diálogo de recuentos, sin ver IDs, contenido, nombres, archivos ni rutas. La lectura
está limitada al diario local y se ejecuta en el worker de la pantalla por petición
explícita, nunca periódicamente. El acceso privado vigente se comprueba al solicitar,
antes de consultar y antes de mostrar. Si cambia de pantalla o la actividad se pausa,
no se presenta un resultado pendiente; el diálogo se cierra al pausar o si se pierde
el acceso privado mientras está abierto.

El diario se limita a su ventana actual de 200 eventos. Los IDs `evt:<id>` corresponden
a esta instalación de Room, no son estables entre reinstalaciones. El inventario indica
explícitamente que no representa la totalidad del archivo.

Un evento `visual_memory` incluye el objeto `visual_record` con UUID, revisión y fecha.
Se valida que coincidan las fechas del diario, del evento y del registro. Sólo entonces
se emite una referencia estructural al registro visual. Se conserva el flag declarado
`localOnly` como información, no como prueba de consentimiento ni de que el archivo
haya sido protegido o no enviado al servidor. El enlace no prueba identidad, presencia
del archivo original, ni que el contenido generado por el modelo sea correcto.

## Origen explícito de los nuevos turnos

En nuevos envíos del chat, la UI genera un UUID de episodio y una modalidad explícita
(`written` o `voice_transcript`) al despachar el texto. El motor conserva ese mismo
UUID en los recuerdos declarativos canónicos que escribe a partir de ese turno,
incluidas las reanudaciones del mismo turno tras una verificación. Si no hay evento
bruto en el diario (por ejemplo un turno de voz en directo), se mantiene el UUID
canónico pero no se afirma relación con un evento inexistente.

El diario existente, con sus mismos permisos y rutas, añade sólo esos dos campos al
evento bruto. Room guarda la referencia, modalidad y clase de fuente como etiquetas
`episode_id:`, `origin_modality:` y `episode_source:`. La restauración conserva sólo
metadatos válidos; un texto bruto reserializado continúa siendo una copia del
transcript, no una declaración canónica. No cambia la autoría: el mensaje bruto
continúa siendo de autor desconocido, y la escritura de hechos sigue requiriendo
las comprobaciones de identidad del motor. No se da autoridad a invitados o ficción
por compartir la modalidad o el UUID.

El inventario muestra los recuentos separados de escritura, transcripción y origen
desconocido. `episode_links` relaciona únicamente un evento bruto no ambiguo con
registros canónicos que declaran el mismo UUID y modalidad. Es una relación estructural
de despacho, no prueba de que el hecho, reconocimiento de voz o autor sean correctos.
Los eventos viejos sin metadatos explícitos permanecen desconocidos. No se vincula
por coincidencia de fechas ni palabras. Los anteriores enlaces visuales estructurales
permanecen separados en `verified_links`.

No se capturan ni suben nuevas grabaciones, fotos ni archivos. El reconocimiento de
voz sigue siendo una transcripción temporal, sin referencia durable a una grabación;
por ello `audio_linkage_available` permanece falso. El diagnóstico no incluye textos,
nombres, descripciones, imágenes, audio, rutas remotas ni credenciales; los UUID
internos se muestran únicamente como recuentos en la interfaz.

## Próxima fase, no incluida en esta PR

1. Auditar permisos de captura y almacenamiento, semántica real de `localOnly` y cifrado
   de originales antes de permitir cualquier subida nueva.
2. Extender los identificadores explícitos de despacho a referencias de evidencia visual
   y, sólo tras la auditoría de permisos, audio. Distinguir observación y deducción.
3. Diseñar recuperación semántica con validación posterior por evidencia exacta, control
   de acceso y pruebas de falsas asociaciones. Un timestamp cercano no demuestra un vínculo.
4. Evaluar un eventual índice remoto versionado cifrado como un cambio independiente;
   no usar la estructura de diagnóstico como manifest global o respaldo.

Inspiración científica: [HippoRAG (NeurIPS 2024)](https://proceedings.neurips.cc/paper_files/paper/2024/hash/6ddc001d07ca4f319af96a3024f6dbd1-Abstract-Conference.html),
[LoCoMo (ACL 2024)](https://aclanthology.org/2024.acl-long.747/).
El presente cambio es sólo una pieza de inventario y no demuestra mejora de memoria o AGI.
