# Llevar una ficha de plan a otro teléfono

En el primer móvil, abre **Planes y resultados**, selecciona el plan y pulsa
**Guardar ficha para otro móvil…**. Elige dónde guardar `Salve-plan.json`.
No se envía de forma automática. La ficha no está cifrada, y el objetivo y
el esquema pueden contener texto privado; guarda la copia donde tú elijas.
El plan original sigue en su estado anterior.

En el segundo móvil, entra en **Planes y resultados → Abrir plan de otro móvil…**
y selecciona la ficha. La vista previa muestra el objetivo, el estado tal como
se guardó, el esquema y el número de pasos con resultado. No crea una tarea.
Puedes cerrar la ficha o poner el objetivo en el editor, cambiarlo y pulsar
**Crear plan**. Si tienes los dos móviles activos, pausa el plan original
antes de iniciar el nuevo para evitar trabajo duplicado.

## Qué se transfiere y qué no

Se transfiere una ficha de lectura de un plan, no su historial completo ni su
diario ejecutable. El archivo, incluso si es válido, no prueba que una tarea
se completó. No lleva recibos de herramientas, código, permisos, credenciales,
identificadores ni una orden pendiente. No cambia Room, WorkManager, pCloud ni
las reglas de ejecución de Salve. El plan nuevo comprueba sus fuentes otra vez.
La migración del mismo punto de ejecución necesita una forma de autenticar el
origen y validar el alcance de cada recibo.

## Comprobaciones

- JVM: ida y vuelta con diarios sintéticos, estados y contadores; exclusión de
  permisos y datos de ejecución; rechazo de archivos excesivos, inválidos o
  con campos ajenos al formato.
- Android/Robolectric: una ficha abierta y luego puesta en el editor no crea
  nada; solo «Crear plan» crea un plan local, con ID nuevo y sin recibos ni
  código heredado. Pendiente de CI.
- Prueba manual pendiente: guardar una ficha con un plan en pausa en el primer
  teléfono, abrirla en el segundo y confirmar que no aparece trabajo nuevo
  antes de tocar «Crear plan». Repetir con un archivo truncado y comparar que
  el plan original no cambió.
