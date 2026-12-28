# Modo llamada temporal por defecto

## Qué cambia

La pulsación de Hablar o mantener pulsado el avatar ya abre la conversación por voz. Con esta revisión, una conversación que el usuario abre explícitamente usa la fuente de audio Android VOICE_COMMUNICATION, prestando la misma sesión de comunicación temporal que gestiona su propia conversación. No adquiere una segunda sesión por cada frase. Si el dispositivo tiene una llamada activa o no puede adquirir una sesión libre, no se activa un micrófono alternativo en silencio.

El sistema solicita el altavoz temporal solamente cuando la lista de salidas confirmada es interna. Bluetooth, auriculares cableados, USB, dispositivos externos o rutas desconocidas conservan la salida. Se comprueba la conexión al entrar, durante captura y durante la sesión. Al conectar un externo se retira la solicitud de altavoz propia; al volver a salidas internas se puede seleccionar de nuevo el altavoz, como preferencia del usuario. No se repite la petición si la ruta no cambia. No se cambia el volumen, no se fijan preferencias globales y no se modifica Enfoque de voz de Samsung. Sólo el panel del sistema puede mostrar esa opción si ofrece compatibilidad.

La conversación conserva su solicitud de comunicación mientras está explícitamente abierta, incluida la sesión manos libres con notificación visible al apagar pantalla. Al terminar, cancelar, fallar o salir de una sesión sin servicio foreground se cierran micrófono, foco y solicitudes propias. Una llamada externa interrumpe el flujo. El modo pasivo/palabra de activación conserva su ruta anterior: no solicita comunicación ni altavoz; el botón separado Dictar un mensaje conserva el reconocimiento explícito de Android. Android Auto conserva su ruta. La decisión de entrada se mantiene al solicitar permiso y reanudar la pantalla.

## Modelo y evidencias

En el modo oídos E2B, el WAV se entrega directamente a Gemma vía hearPrepared con el proyector BF16 existente, y su percepción textual se entrega a la fase de respuesta y razonamiento. No es el dictado Android ni audio extremo a extremo de la respuesta generada. Si falla BF16 o un oído de la conversación en modo llamada, no se activa dictado automáticamente. El indicador de auriculares se activa tras PCM válido y se apaga al acabar la captura, no durante la inferencia. El recibo de captura conserva fuente, eco, ruido, modo efectivo y dispositivos reales cuando Android los informa.

La prueba Oído directo ofrece Modo llamada en el botón principal: continúa siendo una acción explícita con preparación local antes del micrófono, y no llama ni graba al abrir el panel. Otras rutas conserva Reconocimiento (fuente anterior) y Conservar ruta (sin pedir altavoz). Los ensayos sintéticos y BF16/F16 no cambian.

## Validación pendiente

Las pruebas JVM simulan salida externa, conexión/desconexión, modo ocupado, cancelación, rechazo, cesión de sesión sin duplicarla, descarte de audio si otra llamada toma el modo, y restauración propia. Las comprobaciones de puntos de entrada inspeccionan las rutas reales de avatar, botón, wakeword, diálogo y modelo. La calidad acústica, la salida efectiva y la compatibilidad Samsung se deben confirmar en el dispositivo después de instalar, con una acción voluntaria de Bryan.