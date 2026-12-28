# Reanudación de conversación tras hablar

Incidencia física: una conversación iniciada por Hablar terminó la respuesta TTS y dejó el estado «Enseguida te escucho…» durante más de un minuto. El registro tenía `TTS_FINISHED_OK` y métricas `COMPLETED`, pero no el siguiente `LISTEN_STARTED`. No había grabación activa. Esto distingue la reanudación del turno de una mala interpretación acústica o una descarga.

## Defecto reproducible

El adaptador del bucle programaba un único `Handler` y en su callback llamaba a `apply(loop.tick(now()))`. Si se ejecuta antes del plazo monotónico (aunque falte solamente 1 ms), `tick` devuelve `NONE`. `apply` retorna sin volver a programar. El estado permanece activo, pero no existe otro plazo registrado. El mismo defecto afecta la espera tras TTS, la continuación de una frase y los límites de seguridad. La prueba JVM reproduce el callback anticipado e incluso una segunda ejecución anticipada; no demuestra que esa diferencia de reloj concreta ocurrió en el teléfono del usuario.

`VoiceDeadlineWatchdog` conserva una sola tarea pendiente, vuelve a programar plazos no vencidos y la cancela al terminar. Mantiene el margen anti-eco de 300 ms, los límites del bucle, los tokens revocables, la preparación BF16 y toda la política de rutas/permisos. Si las métricas no admiten un turno nuevo, se cierra con un error explícito en lugar de dejar `LISTENING` sin captura. No cambia el modo temporal de comunicación ni fuerza ningún micrófono tras un cierre.

El estado de preparación no anuncia que escucha; el indicador de cascos sigue dependiendo del primer PCM (o disponibilidad del reconocedor de Android en su ruta explícita). El registro añade eventos exclusivamente técnicos `TTS_REARM_PENDING`, `WATCHDOG_EARLY_REARM`, `CAPTURE_READY` (sin guardar audio ni transcripciones).

## Validación física pendiente

Abrir Hablar de forma explícita, decir una frase cuando aparezca «Habla ahora», dejar terminar TTS. Debe haber `TTS_FINISHED_OK` → `TTS_REARM_PENDING` → nuevo token `LISTEN_STARTED` → `CAPTURE_READY` antes del aviso de hablar; repetir varias rondas. Si Android informa `NORMAL` cuando no hay captura/reproducción, eso por sí solo no confirma que la petición temporal haya desaparecido. Solo la comprobación efectiva en el siguiente `AudioRecord` permite conocer la ruta y sus efectos. Terminar/Salir durante la espera debe impedir cualquier captura posterior y liberar recursos. No se toca el teléfono en las pruebas JVM.