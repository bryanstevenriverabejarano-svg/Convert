# Contrato de respaldo inmutable de dibujos — experimento local (v1)

**No está conectado a pCloud ni a Android.** No se programa ningún worker ni se cambia
CloudSyncManager, PCloudProvider o el repertorio. No hay acceso ni transferencia de datos
reales. La validación utiliza un proveedor simulado y claves AES efímeras generadas durante
las pruebas. Un resultado VERIFIED sólo se refiere al proveedor que se inyectó.

## Contrato de transporte

- Entrada: bytes exactos del archivo local `savedv1<sha256>` y un validador de esquema
  y geometría. La futura integración tendrá que usar el lector/validador real del archivo
  inmutable, no otro parser que sólo acepte un JSON.
- La clave AES es suministrada por una integración explícitamente autorizada. El contrato
  no la escribe ni la transmite. No se resuelve todavía generación, custodia, recuperación
  entre instalaciones o rotación de claves. Android Keystore por sí solo no recupera la
  misma clave después de reinstalar.
- Un objeto cifrado con AES-GCM y un manifiesto también cifrado. Los identificadores remotos
  son UUID aleatorios; la ruta es información autenticada adicional. El manifiesto vincula
  objeto, tamaño, SHA-256 del ciphertext, SHA-256 del original mediante su clave y fecha.
  Ni los nombres ni el hash del dibujo aparecen en los nombres de archivo. El tamaño y
  patrón de acceso pueden seguir siendo observables por el proveedor.
- Se puede volver a validar una pareja sellada persistida externamente tras un reinicio,
  conservando los IDs y bytes. No se implementa todavía la cola durable.
- `ImmutableRemote` exige una operación atómica **crear si no existe**, no un upload
  ordinario. Las lecturas deben distinguir FOUND/MISSING/ERROR y aplicar el límite
  antes de descargar o asignar bytes. El PCloudProvider actual no ofrece este contrato:
  su upload verifica checksum pero no garantiza creación exclusivamente. No conectar
  el componente hasta comprobar y probar una primitiva realmente equivalente.
- Publicar objeto primero; volver a leer y comparar exactamente ciphertext, sólo
  entonces publicar el manifiesto. Nunca se reescribe un objeto/manifiesto distinto.
  Tras un fallo intermedio puede quedar un objeto sin manifiesto: no se considera
  copia disponible y no se borra automáticamente. Reintento idempotente.
- Recuperación: manifiesto cifrado → autenticar → descargar objeto limitado →
  verificar tamaño y hash → autenticar → verificar digest del archivo original y
  validador de formato → **cuarentena**, mediante un puerto atómico de sólo inserción.
  Un manifiesto existente con objeto ausente es INCOMPLETE, distinto de MISSING y ERROR.
  No existe operación de restauración al repertorio o de activación del dibujo.
- Límites: 512 KiB de original, manifiesto 4 KiB, tamaños de ciphertext acotados,
  máximo 12 operaciones y 4 MiB reservados por presupuesto configurable. El presupuesto
  cobra el máximo de cada lectura; una cuota agotada nunca justifica sobreescribir
  ni publicar un manifiesto prematuramente.

## Antes de conectar una implementación real

1. Fusionar primero el archivo local inmutable y conectar su validador completo.
2. Diseñar y aprobar manejo/recuperación del secreto del propietario. No enviar clave
   con ciphertext ni activar copias nuevas sin consentimiento explícito.
3. Probar create-if-absent, concurrencia, límites y errores del proveedor real en sandbox
   autorizado con datos sintéticos.
4. Vincular la sincronización de hitos a la confirmación de copia inmutable disponible.
   El JSON mutable de hitos ya sincronizado no demuestra una copia original.
5. Implementar una cuarentena real atómica y una restauración explícita independiente
   que vuelva a validar antes de incorporar una copia local. Nunca restaurar por clave
   de tema, mover originales existentes ni migrar hitos históricos sin evidencia.
