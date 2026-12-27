# Taller HTML local (primera etapa)

En el chat de Salve, escribe por ejemplo:

> Crea una página HTML: una ficha breve sobre los planetas interiores, con título, lista y tabla.

La petición explícita se dirige al modelo **local del teléfono**, sin contexto de recuerdos, puente remoto ni historial. La conversación conceptual sobre HTML no crea archivos. Se muestra el código fuente como texto literal; la validación sólo comprueba una estructura HTML estática acotada, no la calidad, exactitud factual ni diseño de la página. Si falla, se permite una corrección local y, si tampoco es válida, no se escribe nada.

**Guardar archivo local** requiere pulsar el botón del borrador dentro de una sesión del dueño realmente verificada. La confirmación es de un solo uso, caduca a los tres minutos y se invalida si cambia la verificación. El archivo se guarda en la carpeta privada del taller, con nombre saneado y sufijo aleatorio; no se sobrescribe ningún archivo. La escritura sólo se da por completada si se leen los bytes y coinciden tamaño y SHA-256, además de volver a validar la estructura.

El chat muestra una tarjeta del archivo real, con huella, **Ver código**, **Abrir archivo** y **Compartir archivo**. Ver código usa un TextView (no WebView). Abrir o compartir exige otro gesto humano y el selector de Android con permiso de lectura limitado al archivo. Salve no navega por sí sola ni envía el archivo a otras apps. Escribe «mis archivos HTML» para volver a abrir las tarjetas de hasta ocho archivos locales recientes; no se depende de que sobreviva el historial del chat.

Esta etapa sólo admite HTML estático: etiquetas estructurales, texto, listas y tablas, sin scripts, CSS, imágenes, enlaces, formularios, iframes, recursos externos ni red. No compila ni ejecuta código de propósito general y no acredita que el resultado cumpla plenamente el encargo. Los archivos no se añaden a memoria autobiográfica, pCloud ni backup Android; cualquier compartición externa queda bajo control del usuario en el selector.
