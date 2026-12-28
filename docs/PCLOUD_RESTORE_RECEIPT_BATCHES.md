# Recuperación de pCloud por bloques de recibos locales

Base: #724, `5928dcd918edd40fcf25d4da514950ac50707271`.

## Qué mejora

La recuperación ya descarga hasta 150 eventos por turno manual o 200 por trabajo de fondo, con plazo y tamaño máximos. No obstante, cada lote hacía una consulta Room por cada archivo de la lista remota, aunque el recibo ya existiera. Ahora usa una ventana de 128 claves exactas, descartando la ventana anterior. Se mantiene la prioridad original de las revisiones nuevas, incluida la protección contra resurrección de perfiles borrados, y los recibos confirmados siguen evitando descargas repetidas.

Ejemplo reproducible con 4.097 rutas sintéticas: 33 consultas frente a 4.097; no se pierde el recuerdo más antiguo, y el resultado del SQL puede venir en cualquier orden. Esto mide **consultas de recibos**, no tiempo de transferencia ni rendimiento real de pCloud. La lista de rutas sigue viniendo del endpoint actual, sin paginación remota añadida. Nunca se cargan todos los contenidos de memoria a la vez.

Se distingue un evento remoto aceptado (incluye diario, duplicados y tombstones) de un registro de memoria realmente incorporado o actualizado. Se conserva el conteo de eventos para la ruta histórica `restoreEvents`. La restauración manual no afirma ausencia de recuerdos nuevos si el inventario quedó pendiente, hubo un error, archivos rechazados, o fue cancelada. Al cancelar, el trabajo manual no vuelve a solicitar inmediatamente otro trabajo ni restaura la mente adicionalmente; se mantiene la programación automática preexistente. Se conservan las comprobaciones de autorización, pausa, tamaño, límites de tiempo y procedencia.

No se modifica el esquema de datos, no se borran registros ni se cambian credenciales, reglas de almacenamiento o envío. Tampoco se lee la cuenta real. El estado de la recuperación local de eventos no prueba que pCloud contenga cada imagen o conversación imaginable, y no certifica el estado de subida del outbox.

## Pruebas

- 7 casos JVM Java 8: inventario grande, ventana acotada, resultado SQL desordenado, reintento/relectura, duplicados de listado, fallo de consulta, conteo y mensajes parciales.
- Prueba Room/Robolectric añadida: recibos persistidos tras reapertura, filas ausentes/aceptadas/rechazadas y namespace de perfil separado; tres consultas de hasta 128 claves para 301 rutas. Pendiente del CI Android.
- Sin uso del teléfono ni acceso a pCloud en este cambio.
