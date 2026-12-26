# Inventario local de episodios (v1)

## Alcance actual

Este incremento prepara una proyección **en memoria, sólo lectura** del diario local.
No crea una base nueva, no modifica archivos, recuerdos ni grafo existente, no sincroniza
con pCloud, y no guarda identificadores ni metadatos adicionales. La llamada de diagnóstico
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

`CloudMemoryImporter.serialize` serializa memorias como texto y etiquetas, sin preservar
su ID Room. `ConversationSession` dispone de rol, contenido y fecha, pero el checkpoint
no preserva modalidad ni un ID de episodio compartido. El reconocimiento de voz devuelve
una transcripción temporal, sin referencia durable a una grabación. Por tanto el
inventario no afirma que un texto venga de voz, no vincula eventos distintos por mera
coincidencia horaria y no inventa enlaces multimodales. La lista de asociaciones
aproximadas permanece vacía. No incluye texto, nombres, descripciones, imágenes, audio,
rutas remotas ni credenciales.

## Próxima fase, no incluida en esta PR

1. Auditar permisos de captura y almacenamiento, semántica real de `localOnly` y cifrado
   de originales antes de permitir cualquier subida nueva.
2. Diseñar identificadores estables por episodio y referencias de evidencia en el momento
   de la captura consentida, con distinción entre observación, transcripción y deducción.
3. Diseñar recuperación semántica con validación posterior por evidencia exacta, control
   de acceso y pruebas de falsas asociaciones. Un timestamp cercano no demuestra un vínculo.
4. Evaluar un eventual índice remoto versionado cifrado como un cambio independiente;
   no usar la estructura de diagnóstico como manifest global o respaldo.

Inspiración científica: [HippoRAG (NeurIPS 2024)](https://proceedings.neurips.cc/paper_files/paper/2024/hash/6ddc001d07ca4f319af96a3024f6dbd1-Abstract-Conference.html),
[LoCoMo (ACL 2024)](https://aclanthology.org/2024.acl-long.747/).
El presente cambio es sólo una pieza de inventario y no demuestra mejora de memoria o AGI.
