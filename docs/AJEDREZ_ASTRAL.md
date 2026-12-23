# Ajedrez astral de Salve

Desde el chat pide «juguemos al ajedrez». Se abre el tablero y se recupera la última partida local; tú juegas con blancas. Toca una pieza y una casilla legal resaltada, o escribe una jugada en coordenadas (por ejemplo `e2e4`, `e7e8q` para coronar a dama). Para coronar mediante toque eliges dama, torre, alfil o caballo. Volver a Salve no borra el tablero. Nueva partida pide confirmación.

El tablero combina casillas accesibles y piezas con la cuadrícula trazada por `SketchScene`, `SketchAnimation` y `SketchPainter` ya existentes. El motor local de juego amistoso valida ambos bandos, incluido jaque, mate, ahogado, enroque, captura al paso y promoción. Las negras eligen mediante el aprendizaje local descrito abajo, no una inferencia de Gemma ni un motor externo. No es un motor de competición: tablas automáticas por triple repetición o 50 movimientos, detección de material insuficiente en los casos comunes, sin reloj ni arbitraje de torneo.

El archivo de partida contiene únicamente la versión y la lista de jugadas en coordenadas. Se reconstruye desde la posición inicial, validando cada jugada. Se confirma el movimiento una vez persistida la pareja de jugadas; no se ejecuta código de los archivos. Si falla el guardado se mantiene el tablero anterior. El límite es 1.024 medias jugadas.

Puedes jugar sin Internet. Con pCloud ya configurado y habilitado, y acceso privado de Salve, los botones de copia y recuperación solicitan confirmación. La copia contiene únicamente la partida, se guarda en `/Salve/chess/game-v1.json` y debe reemplazarse explícitamente. No es sincronización automática ni se modifica el código de la app. Para recuperar en otro móvil, abre el tablero y selecciona recuperar copia. No se sobrescribe la partida local si no se puede validar o guardar la descarga.

## Aprender jugando, no recibir estrategias

La política de negras empieza con 120 pesos a cero. No contiene aperturas, valores relativos de piezas, heurística de centro, búsqueda de mejores respuestas ni entrenamiento previo. Reutiliza el verificador de reglas para enumerar las jugadas permitidas. Las características de cada candidata son hechos geométricos del tablero (pieza, destino, captura y piezas atacadas); ninguna recibe una puntuación inicial preferente. Con probabilidad del 15% explora una jugada legal al azar, y desempata al azar.

Después de que Salve mueva, conserva provisionalmente las características de su decisión. Cuando el humano realmente responde, actualiza pesos en función de las capturas observadas (+1 por pieza capturada, −1 por pieza perdida, sin valores superiores impuestos a la dama). Un mate real añade +4 si gana y −4 si pierde; tablas suman cero. No simula la respuesta contraria ni se atribuye victorias hipotéticas. La recompensa de capturas se atribuye a la decisión inmediatamente precedente; el resultado final también se distribuye sobre decisiones recientes con una traza que se atenúa a 0,65 por turno. Aún no aprende secuencias largas ni garantiza mejorar su nivel. Puede jugar peor que la estrategia fija inicial durante la exploración.

El aprendizaje se limita a este juego: 120 pesos acotados y 120 trazas acotadas, estado de hasta 8 KiB validado, una evaluación por respuesta real, ninguna tarea en segundo plano, sin red ni modificaciones del modelo lingüístico. El progreso y el tablero se guardan juntos en la misma transacción de preferencias bajo el bloqueo existente. Las estadísticas distinguen experiencia observada de habilidad demostrada. Una partida restaurada o abandonada no se reentrena; Nueva partida conserva los pesos, descarta el turno pendiente. Reiniciar aprendizaje pide confirmación y mantiene el tablero. pCloud conserva el formato anterior, copia solo la partida y no transporta esta política entre dispositivos.

## Prueba de aceptación en Android

1. Di «juguemos al ajedrez», verifica el tablero y su animación.
2. Intenta `e2e5`; no debe cambiar nada. Juega `e2e4` y verifica la respuesta legal de Salve.
3. Cierra y abre el tablero; debe conservar piezas, historial y turno. Nueva partida cancela o reemplaza solo con confirmación.
4. Si tienes pCloud conectado y autorizado, guarda una copia y recupérala deliberadamente en tu segundo móvil. Sin conexión sigue siendo posible jugar.

5. Juega varios turnos, observa el contador y las capturas/pérdidas; cierra y vuelve a abrir. Una jugada ilegal no aumenta el contador. Nueva partida mantiene experiencia; Reiniciar aprendizaje la borra sin alterar las piezas.
