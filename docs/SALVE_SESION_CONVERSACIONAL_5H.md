# Avisos de identidad: aplazamiento conversacional de apertura

## Uso visible

En **IA y cámara → Sesión → Elegir duración**, selecciona de una a cinco horas.
Android solicita una comprobación fuerte explícita (credencial del dispositivo o biometría fuerte).
Esta comprobación sólo autoriza el ajuste local de comodidad: **no modifica la sesión de
propietario ni su ventana de verificación, y no abre recuerdos, voz privada, pantallas
o acciones sensibles**. Los puntos críticos, pedidos expresos de verificación y comprobaciones
privadas mantienen exactamente su anterior comportamiento.

Durante el plazo se omite únicamente el aviso automático «Salve quiere saber que eres tú»
al abrir/reanudar la aplicación. La duración es absoluta, no se renueva conversando,
cerrando o abriendo, y se verifica con los relojes de pared y monotónico.
Se puede desactivar en cualquier momento desde **Reanudar avisos**. Por defecto no hay
aplazamiento activo.

## Persistencia y límites de Android

Se guarda en el directorio local excluido de copias de seguridad de la app únicamente una
ventana temporal cifrada con una clave no exportable de Android Keystore, vinculada a
autenticación fuerte y a dispositivo desbloqueado. No se guarda contraseña, información de
identidad, ni recibo que conceda permisos privados. No se sincroniza pCloud ni se cambia su configuración.

En Android compatible (API 30 en adelante y soporte real de credencial/clave), cerrar o
terminar el proceso y volver a abrir en el mismo arranque puede conservar el aplazamiento
únicamente si la ventana no expiró, el arranque y ambos relojes siguen siendo coherentes,
el dispositivo está actualmente desbloqueado y Android todavía permite descifrar con esa
clave. Si no puede comprobar cualquiera de estas condiciones, se revoca y vuelven los avisos.
La clave y el archivo se revocan al desactivar, al cambiar de interlocutor, al revocar la
verificación del propietario o si el proceso observa la pantalla apagada/cambio de usuario.

Una aplicación detenida no puede observar que Android se bloqueó y luego desbloqueó
mientras estaba muerta. Android Keystore valida la credencial y el desbloqueo actuales,
no certifica el historial de bloqueos. Por tanto **no se afirma detectar un bloqueo intermedio
no observado**: el aplazamiento sólo puede continuar con prueba válida actual y dentro
de la ventana original. Esto no es un acceso privado ni una sesión de propietario.
Un reinicio, prueba inválida, dispositivo actualmente bloqueado, reloj inconsistente
o clave inaccesible dejan desactivado el aplazamiento.

Si el dispositivo no admite esta prueba o revocación observable, se mantiene el
comportamiento anterior, sin alternativa que reduzca la seguridad.

## Validación

Las pruebas JVM cubren persistencia del registro, plazo absoluto, expiración,
prueba inválida, bloqueo actual, reinicio, manipulación del reloj, y separación completa
de las comprobaciones privadas. La aceptación de la clave Android y la reapertura real
requieren prueba en dispositivo con autorización expresa, sin guardar ni introducir
credenciales desde código.
