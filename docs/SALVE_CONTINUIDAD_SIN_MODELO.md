# Continuidad cuando el modelo no responde

El controlador conserva el diario local. Si el modelo devuelve un error,
antes de bloquear el plan comprueba si un resultado acotado se puede
entregar sin él:

- **Cálculo aritmético literal:** reutiliza el recibo exacto guardado. Si el
  plan aún no tiene pasos, usa una vez la herramienta local que ya existe.
  El verificador independiente coteja tanto el recibo como el resultado.
- **Lectura explícita de una URL:** exige el recibo completo en este
  dispositivo, con la URL y el identificador de la llamada exactos. No
  vuelve a descargar la página ni inventa un resumen. El texto sigue en
  el recibo original.
- **Todo lo demás:** mantiene el estado anterior (bloqueado o parcial).
  No acepta lecturas parciales o distintas, no termina una comparación
  de varias fuentes, no ejecuta código y no acredita una ficha externa.

No cambia el flujo cuando el modelo responde normalmente. Se conservan
los permisos, los límites del diario y la cancelación. Una ficha de otro
móvil no puede fabricar un recibo: tras confirmar un plan de cálculo en el
nuevo teléfono, Salve puede producir un nuevo recibo local, no hereda el
original.

## Comprobaciones

Antes del cambio, tres regresiones fallaban: cálculo sin modelo, lectura
persistida tras una interrupción y pérdida del cálculo al fallar el
revisor. Con el cambio pasan 73 pruebas JVM, incluida la prueba que
descarta lecturas incompletas, ajenas o insuficientes para la tarea.
Los fixtures usan un diario serializado y herramientas simuladas.
Quedan pendientes la CI Android y un teléfono con su modelo deshabilitado.
