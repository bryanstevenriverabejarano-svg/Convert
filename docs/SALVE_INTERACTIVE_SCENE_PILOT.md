# Piloto: escena interactiva temporal nativa

Entrada escrita en chat: `Escena interactiva: 3 vasos, canica, 3 intercambios`.
También admite 2–6 vasos, canica/manzana, y 1–8 intercambios (3 por defecto). Este primer contrato cubre vasos idénticos y un objeto que se oculta; no pretende dibujar cualquier objeto ni implementar física 3D.

El modelo de texto local residente elige una especificación de una línea con posiciones horizontales normalizadas crecientes, identidad permanente del vaso que contiene el objeto y secuencia de intercambios entre identificadores permanentes. El motor comprueba límites y separaciones, no interpreta código ni URLs, y rechaza especificaciones inválidas. Los valores elegidos por el modelo se distinguen de las formas procedurales del Canvas nativo. No es una animación prefabricada ni una imagen generada por el modelo.

El objeto pertenece al vaso, no al hueco. Por ejemplo A/B, B/C mueve B de posición 2 a posición 3, con orden C,A,B. La máquina de estados permite observar, mezclar, elegir una sola vez tras terminar y revelar el acierto/error. Las entradas repetidas y fuera de fase no cambian el resultado. No hay puntos persistentes.

La tarjeta temporal de chat no entra en mensajes, estado de recreación, archivos, nube ni herramientas. Se borra al cerrar el panel, comenzar otro turno, pausar o perder la sesión. El texto exacto del comando no se añade a la conversación ni al modelo; solo recibe enteros y enum aprobados por el parser, mediante el adaptador aislado residente ya existente. Si no está cargado, no está frío o la salida no es válida, se indica fallo; no hay red, descargas, fallback de plantilla ni texto inventado.

Prueba física: abrir chat como propietario verificado o invitado declarado, con modelo E2B residente ya preparado; escribir el comando, mirar el objeto, pulsar Mezclar vasos y tocar un vaso/numero al acabar; abrir otra escena o cerrar y comprobar que la anterior no se restaura. Comparar resultado real contra los movimientos visibles. El piloto no crea una escena por voz ni ejecuta JavaScript. No se afirma aprendizaje o comprensión física del modelo.
