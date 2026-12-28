# Laboratorio general de objetos: motor 2D (primera capa)

A diferencia del piloto de vasos, este contrato representa múltiples objetos independientes y no implementa reglas de un juego específico. No modifica avatar ni su motor, recuerdos, voz, nube ni interfaz de chat. Todavía no está conectado al modelo ni al renderizador del móvil: es una capacidad de geometría/estado y un contrato para su integración posterior.

## Especificación tipada
```
LAB1
O PELO PATH DIBUJO1 WHITE 400 450 20 100 ON
O MESA RECT - GRAY 650 650 0 120 ON
O BOLA CIRCLE - BLUE 250 250 0 50 ON
ON TAP BOLA MOVE MESA 600 700
ON TAP MESA ROTATE MESA 45
```
El importador recibe una selección explícita de dibujo vectorial ya autorizada. El identificador temporal DIBUJO1 no es una ruta, URL ni clave de biblioteca. Hace copia de los trazos, conserva proporción y origen (usuario/modelo), limita y rechaza coordenadas inválidas; no persiste ni modifica el dibujo. No carga texturas, imágenes rasterizadas ni archivos de terceros. Figuras nativas alternativas: círculo, rectángulo, triángulo. Los trazos no se rellenan ni se inventa una región de impacto a partir de su caja.

El mundo es 1000×1000; x/y centro, rotación absoluta grados −180..180, escala uniforme 10..250. Se verifica la geometría transformada, incluidas las esquinas de rectángulos/triángulos y trazos rotados. No física 3D ni sombras/bones todavía. Colores son enum, no instrucciones.

Acciones tipadas con revisión esperada: CREATE, MOVE, ROTATE, SCALE, SHOW, HIDE, REMOVE. Se aplican atómicamente a copias de estado y se comprueba la autorización justo antes de confirmar. REMOVE solo elimina la instancia temporal, no el dibujo. IDs permanentes durante la sesión, sin reutilización. No se interpreta JS, código, rutas, red, sistema ni comandos de dispositivo. Los gestos TAP/DRAG seleccionan la figura visible superior por su geometría (no una caja para el dibujo), y generan recibo antes/después. Un gesto puede activar una regla validada; ésta nunca desencadena otras por sí misma. Una acción inválida no produce cambio parcial ni un recibo de éxito.

Límites: 12 objetos simultáneos, 48 IDs por sesión, 4 dibujos de máximo 32 trazos/256 puntos, 16 acciones por lote, 8 reglas, 32 recibos, texto de especificación máximo 4096 caracteres. La revisión evita aplicar decisiones del modelo a estados viejos. Pérdida de acceso cierra la copia temporal y vacía las referencias locales; no reabre aunque posteriormente se verifique de nuevo. La interfaz futura debe pasar un predicado enlazado a la misma sesión, no un permiso genérico, y llamar close al salir.

## Integración siguiente
1. Adaptar el estado a un Canvas nativo de chat/laboratorio (separado del avatar); dibujar cada forma/segmento en orden de composición, aplicar escala y rotación con los mismos valores del motor. El renderer no se encarga de decidir aciertos ni de alterar estado.
2. En un flujo explícito y verificado, seleccionar un dibujo de Salve/usuario ya visible y pasar una copia autorizada al importador; distinguir originales, geometría simplificada y no inventar partes ocultas. Nada de consultar la biblioteca por IDs propuestos por el modelo.
3. Dar al modelo local una gramática de este contrato y solamente observaciones geométricas verificadas acotadas (IDs temporales y estados, no texto privado ni originales no autorizados). Cada lote pasa validación y revisión. Mostrar al usuario lo que se movió y lo que se rechazó, no afirmar conocimiento a partir de una simulación.
4. Avatar: adaptador futuro independiente, inicialmente vinculado únicamente a controles de rig explícitamente aprobados. No modificar identidad, anatomía ni recursos originales. Requiere pruebas de movimiento, articulación y límites visuales antes de llamarlo control corporal.

## Validación
Pruebas JVM verifican creación múltiple, transformación, reglas sin recursión, tap/drag rotado y visibilidad, estado anterior/posterior, rechazo de lotes, copia de dibujo, acceso revocado, límites y no reutilización de IDs. No se han usado archivos privados, pCloud ni el aparato real. La interfaz y el modelo todavía necesitan su propia integración y prueba física.
