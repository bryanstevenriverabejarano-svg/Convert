# Piloto diagnóstico: confirmación de tonos estacionarios

## Motivo y alcance

En pruebas sintéticas posteriores a #702, el Silero VAD actual rechazó los nueve
controles originales, pero tres de cinco zumbidos mecánicos modulados de una
familia nueva engañaron al detector. Siete cambios de umbral/histéresis no
recuperaron frases cortas perdidas con ruido intenso. No se modifican los
umbrales, ni se promete reconocer palabras o identificar personas.

En **Audio sintético local > Comparaciones > Piloto tonos mecánicos** se puede
ejecutar voluntariamente una comparación sobre 45 clips generados: nueve
controles anteriores; doce zumbidos de frecuencias estacionarias o deriva
suave, con seis semillas deterministas; cuatro frases existentes del TTS local
(Sí, No, Hola, La carpeta naranja...) por seis variantes (original, nivel 1%,
ruido blanco -5 dB, mezcla con zumbido +10/0/-5 dB). Se compara el VAD fijado
antes y después de un filtro diagnóstico, nunca se sustituye el audio original.
El VAD original y la copia son evaluados por el mismo modelo local Silero
v6.2.3 SHA-256
`1a153a22f4509e292a94e67d6f9b85e8deb25b4988682b7e174c65279d8788e3`.

La copia se obtiene con FFT de 1024, avance 256 y ventana Hann. Se buscan
líneas estrechas persistentes en al menos el 72% de tramas activas, con
prominencia >4 frente a su vecindad espectral, y se exige 2..14 picos que
representen al menos 25% de la energía del espectro mediano. Solo se atenúan
los picos y ±2 bins a 0.08 mediante solapado/suma. No se filtran clips de
menos de un segundo. El resultado candidato es una conjunción: ambos
detectores deben admitir voz; si no aplica el filtro se conserva el baseline.
Nunca puede crear una nueva admisión. Un fallo/cancelación figura como no
evaluado, no como una medición. La hipótesis es reducir algunos falsos positivos
de zumbido, no mejorar automáticamente la transcripción.

No hay cambio en el VAD de la conversación, Gemma/BF16, memoria, voz, rutas de
micrófono o permisos. El piloto utiliza solo voz neuronal local ya inicializada
y estímulos conocidos, en RAM; ni red, ni micrófono, ni altavoz, ni envío al
chat. El WAV original y la copia conservan duración; la copia y buffers se
limpian tras usar. Cada recibo guarda solo etiqueta del estímulo sintético,
probabilidades/resumen, estado, latencia y conteos. Conserva la suite anterior
de 72 casos. Límite del diálogo 180 s; filtro 4 s y detector 8 s, comprobados
entre operaciones; se respetan cancelación, exclusión de voz, RAM y temperatura.
No se promete interrumpir inmediatamente una llamada nativa bloqueada.

## Resultados host, no humanos

- 388 clips comparando siete políticas de umbral: ninguna recuperó voz breve
  perdida. Aparecieron 3/50 falsos positivos en controles nuevos.
- 292 clips con filtro directo: eliminó seis falsos positivos nuevos, pero
  introdujo tres; no debe sustituir el VAD.
- 200 clips independientes, conjunción: baseline VP116 FP19 VN61 FN4,
  candidato VP116 FP9 VN71 FN4. Sin nuevos falsos rechazos observados; no
  recuperó voz que ya rechazaba el VAD.
- 53 clips adicionales: filtro Java vs Python, cero discrepancias de
  aplicación/veredicto, máximo error 0 LSB de PCM. Conjunción redujo FP6→1.
- Suite exacta de 45 casos de esta PR mediante generador/filtro Java y
  Silero Python CPU local: VP23 FP5 VN16 FN1→VP23 FP0 VN21 FN1; 45/45
  evaluados, 21 filtrados, cinco vetos todos zumbidos; máximo filtro 93 ms
  en ese host. Las 12 pruebas JVM nuevas y el conjunto anterior de voz
  comprueban alcance, inmutabilidad, límites y resultados.

El TTS de una sola voz y los sonidos artificiales no estiman rendimiento de
personas/idiomas ni latencia Android. El piloto debe permanecer voluntario;
ninguno de estos resultados justifica cambiar el detector habitual sin
validación física más diversa.