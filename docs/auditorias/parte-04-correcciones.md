# Auditoría 04 — Herramientas, móvil y navegación
Base de cambios: PR 458 (memoria), commit 546185f. La auditoría original conserva el snapshot e44f7dc. No es una certificación de AGI ni una prueba en hardware real.

- D1: órdenes de ajustes concretas, revisión del valor y lectura MATCHED/DIFFERENT/UNKNOWN; salida de subprocess acotada, timeout; no confundir exit 0 con cambio.
- D2/D3: identificación inequívoca de objetivo, no elegir campo distinto, coordenadas y payload rechazados en vez de truncados, sesión y caducidad monotónica; revisión previa y validación de accesibilidad existente.
- D4: empates de apps devuelven ambigüedad, contexto musical breve y vinculado a sesión; no abrir pantallas de revisión conduciendo; música con sesión ya activa y navegación permanecen disponibles.
- D5: validación de origen Google Imágenes y URL YouTube, límites de datos y dimensiones al decodificar; nunca resolver verificaciones automáticamente.
- D6: solo recibos de páginas con texto observado se presentan como leídas; candidatos separados.
- D7: generación de navegador y URL vigentes para callbacks, reintentos acotados, navegación manual sin reenviar formularios.
- D8: HTTPS público, clasificación conservadora IPv6, dominios conocidos en WebView y validación del destino DNS; enlace fuera del ámbito requiere interacción del usuario. La comprobación no fija el socket de Chromium; no equivale a aislamiento de red completo.
- D9: JSON completo, revisión de receta antes de guardar/ejecutar, cancelación, timeout y rechazo de callback tardío; no equivale a conseguir objetivo externo.
- D10: eliminada publicación demostrativa, sólo borrador HTML local, datos inertes y revisión exacta. No hay proveedor de publicación configurado.
- D11: diario privado en vista local, no logcat; no locución del contenido.
- D12: pausa persistida, acceso privado, retos de modelo y sueño aislados sin promoción durable. Los retos explícitos del dueño conservan el laboratorio simbólico verificable. Restauración de pCloud sigue requiriendo decisión del dueño.

Prueba local JVM: 142 pruebas de herramientas y red, incluidas nuevas regresiones. Pendiente Android CI, hardware (Shizuku, accesibilidad, WebView y voz), pCloud real. Las revisiones de sesión no sustituyen los permisos de Android ni permiten saltar las confirmaciones de otras aplicaciones.
