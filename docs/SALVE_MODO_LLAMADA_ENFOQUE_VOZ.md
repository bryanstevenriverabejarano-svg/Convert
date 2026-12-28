# Modo llamada local y Enfoque de voz de Samsung

En la versión anterior, el diagnóstico **Modo llamada** utilizaba únicamente la fuente de grabación
`VOICE_COMMUNICATION`. No solicitaba el modo de audio de comunicación. AEC y NS son efectos públicos
de Android: que ambos estén activos no verifica que Samsung haya activado Enfoque de voz.

La prueba nueva solicita temporalmente `MODE_IN_COMMUNICATION` mediante el permiso normal
`MODIFY_AUDIO_SETTINGS` (antes no declarado). No se inicia una llamada telefónica ni una conexión,
no se usa `MODE_IN_CALL`, no se modifica volumen, modo de micrófono privado o preferencias.
Se preserva la ruta habitual por defecto; el altavoz temporal requiere una elección explícita
y ausencia de dispositivos externos. Si existe otro modo de comunicación o llamada, no se toma
su control. Se libera únicamente la solicitud propia antes de analizar el WAV y también al cancelar
o ante un fallo. La voz manos libres normal usa el mismo mecanismo de propiedad y no borra rutas
ajenas al cerrarse; Bluetooth A2DP, LE, auriculares y USB impiden forzar altavoz.

## Comprobar si Samsung admite la función con Salve (prueba física voluntaria)

1. Abre Oído directo > Modo llamada > Conservar ruta o Altavoz temporal si no hay dispositivos externos.
2. Espera HABLA AHORA; no hables antes de recibir audio. Con la captura activa, desliza dos dedos
   desde arriba de la pantalla para abrir Ajustes rápidos. Si aparece Mic mode / Modo micrófono,
   puedes elegir Enfoque de voz tú mismo. Si no aparece, no se ha demostrado compatibilidad.
3. Vuelve y di una frase breve; el límite de captura sigue siendo 17 segundos. Repite si fue insuficiente.
4. El resultado registra modo anterior, solicitud, modo efectivo, entrada real de AudioRecord,
   salida de comunicación de Android, AEC/NS y cierre. No registra nombres/MAC ni audio bruto.
   El estado de Enfoque de voz sigue siendo **no confirmado por Salve**, incluso si AEC/NS figuran activos.
5. Compara con una prueba de Reconocimiento o con otra de Modo llamada, misma frase y condiciones.
   El panel y la calidad de reconocimiento deben comprobarse en el teléfono: la API pública no
   acredita por sí sola el filtro privado de Samsung, ni la captura de audio implica precisión semántica.

Fuentes oficiales:
- [Samsung: Change the microphone mode](https://www.samsung.com/us/support/answer/ANS10002555/):
  Mic mode disponible en modelos y aplicaciones compatibles; se selecciona desde el panel rápido de una llamada.
- [Android: AudioManager](https://developer.android.com/reference/android/media/AudioManager):
  solicitudes de modo y ruta de comunicación, dispositivo efectivo y liberación al finalizar.
- [Android: Audio Manager self-managed call guide](https://developer.android.com/develop/connectivity/bluetooth/ble-audio/audio-manager):
  elección de dispositivo y confirmación de ruta.
- [Android: MediaRecorder.AudioSource](https://developer.android.com/reference/android/media/MediaRecorder.AudioSource):
  VOICE_COMMUNICATION está adaptado a comunicaciones de voz y puede aplicar procesamiento de eco/ganancia.
- [Android: MODIFY_AUDIO_SETTINGS](https://developer.android.com/reference/android/Manifest.permission#MODIFY_AUDIO_SETTINGS):
  permiso normal para gestionar audio. Aquí solo se usa en sesiones temporales.
