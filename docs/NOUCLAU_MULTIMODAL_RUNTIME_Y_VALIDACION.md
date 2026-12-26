# Salve: modelos locales, ojos, oídos y reparto de cómputo

**Estado verificado en Galaxy S24 Ultra (26/12/2026, #524).** Nouclau y Bryan.

## 1. Los dos modelos de texto

El catálogo de descarga se fija por artefacto y revisión en [models_optional.json](../app/src/main/assets/config/models_optional.json);
la política está en [LocalModelPolicy.kt](../app/src/main/java/salve/core/LocalModelPolicy.kt).

| Uso | Modelo | Cuantización | Archivo de texto | Tamaño exacto |
| --- | --- | --- | --- | ---: |
| **Por defecto** | Gemma 4 E2B sin censura | Q4_K_P | `Gemma-4-E2B-Uncensored-HauhauCS-Aggressive-Q4_K_P-da8593c.gguf` | 3.450.277.824 bytes |
| Selección explícita | Gemma 4 E4B sin censura | Q4_K_M | `Gemma-4-E4B-Uncensored-HauhauCS-Aggressive-Q4_K_M-45b6a33.gguf` | 5.335.285.728 bytes |

- E2B es el modelo pequeño y la descarga predeterminada. Se mantiene una selección explícita del usuario.
- E4B es una alternativa de mayor tamaño. No se promueve automáticamente por detectar más RAM.
- Los números de tamaño son de los archivos, no la RAM total requerida durante la inferencia. También se necesita contexto, caché y buffers multimedia.
- La cuantización, revisión de los modelos y hashes se comprueban contra el catálogo versionado. No se mezclan artefactos de distintas revisiones.

## 2. Ojos y oídos: un compañero por modelo

No son dos modelos de texto adicionales. Cada Gemma necesita su propio archivo multimodal `mmproj` para convertir la imagen o el audio en una representación que Gemma puede interpretar.

| Compañero | Archivo exacto | Tamaño exacto |
| --- | --- | ---: |
| E2B f16 (ojos/oídos por defecto) | `mmproj-Gemma-4-E2B-Uncensored-HauhauCS-Aggressive-f16-da8593c.gguf` | 985.570.240 bytes |
| E4B f16 (si E4B se selecciona) | `mmproj-Gemma-4-E4B-Uncensored-HauhauCS-Aggressive-f16-45b6a33.gguf` | 990.288.832 bytes |

La voz de síntesis (**TTS**, hablar en voz alta) es independiente de los oídos (entrada de sonido).
El catálogo incluye la voz neuronal Piper `vits-piper-es_ES-sharvard-medium-2306b73.onnx`, 76.733.743 bytes.
Conserva su descarga y la preferencia de voz existente; no equivale a que el reconocimiento auditivo ya esté probado.

Hashes SHA-256 fijados, para reproducir el diagnóstico:

| Artefacto | SHA-256 |
| --- | --- |
| E2B texto | `aa866c1e514468f3d0f33971679d63c11b7c9c47acddd1cc5785fc467e52c21d` |
| E4B texto | `d0027dd3a9128d9323e9f282c8bf010a8526c46477584535991dc1a869b56e96` |
| E2B mmproj | `628b7e999f89beef70b32396ae84f59c096e867747d7901f0134064ff672e290` |
| E4B mmproj | `debad39ab9c1152ab67695a674fb35e8375b2320c57bfd5075835d3ccb16c7db` |

La cadena WorkManager de descarga y su validación por artefacto están descritas en
[Modelo principal E2B y compañeros](NOUCLAU_MODELO_E2B_Y_COMPANEROS.md) y [PR #522](https://github.com/bryanstevenriverabejarano-svg/Convert/pull/522).
La cola de Wi-Fi conserva archivos válidos; el éxito de un trabajo de texto no puede acreditar la descarga de visión/audio.

## 3. Arquitectura: tres recursos de cómputo, una inferencia

```text
imagen / audio
  -> proyector multimodal (mmproj, OpenCL Adreno cuando está disponible)
  -> embeddings multimedia (representación numérica)
  -> contexto del modelo Gemma (NPU Hexagon cuando es compatible)
  -> respuesta textual
  -> interfaz / TTS según preferencia

CPU: coordinación de la app, decodificación y otras tareas; puede ser backend de reserva.
```

**Adreno** es la GPU del Snapdragon: ejecuta operaciones paralelas adecuadas para el proyector.
**Hexagon** es el acelerador NPU/DSP: en el S24 Ultra ejecutó la parte de Gemma que interpreta el texto y los embeddings.
No se ejecutan dos modelos de texto a la vez. El proyector usa el dispositivo OpenCL explícito, no una selección genérica de GPU que pudiera confundirse con HTP.

El backend real es observable en `GgufLlm` y la política debe mantener la capacidad de texto aunque falle el proyector. Para el E2B conocido, Adreno se prueba si el backend compatible y la memoria lo permiten, con guardia separada persistida antes de carga e inferencia. Un fallo de carga usa CPU como respaldo si es seguro; no se repite inmediatamente toda una inferencia agotada. En presión térmica moderada o memoria insuficiente se cancela el trabajo multimedia. El E4B conserva las decisiones explícitas y restricciones de memoria, sin asumir que una configuración probada con E2B funcionará igual con E4B.

Puntos de implementación:
- [SalveLLM.java](../app/src/main/java/salve/core/SalveLLM.java): selección, presupuesto y guardia.
- [GgufLlm.java](../app/src/main/java/salve/core/GgufLlm.java): carga serializada de modelos y compañeros.
- [GgufGpuGuard.java](../app/src/main/java/salve/core/GgufGpuGuard.java): cuarentena independiente de texto GPU, NPU y proyector.
- [salve_llama.cpp](../app/src/main/cpp/salve_llama.cpp): JNI, proyección explícita y métricas de fases.
- [PhotoObservationQuestion.java](../app/src/main/java/salve/core/visual/PhotoObservationQuestion.java): ruta visual directa sin recuerdos autobiográficos ni catálogo de herramientas en consultas explícitas.

## 4. Diagnóstico y resultados físicos

**Síntoma:** fotos devueltas como recuerdos sentimentales o con timeout de más de dos minutos, sin descripción visual verdadera.

Se detectaron dos problemas distintos:
1. WorkManager encadenaba la petición de mmproj, pero al heredar la salida de su padre podía repetir la descarga/activación de texto. El archivo visual E2B acabó instalado y se verificó su SHA-256.
2. Con mmproj ya instalado, el modelo de texto se cargaba en Hexagon y `mtmd` hacía la proyección en CPU. Acortar la pregunta visual redujo los tokens, pero no corrigió ese coste de cómputo. #524 selecciona Adreno de forma independiente.

Prueba reproducible: imagen sintética 600×360, fondo blanco, círculo rojo a izquierda, cuadrado azul en centro, triángulo verde a derecha, texto negro **N7**. No dar las respuestas en la pregunta. Usar categoría «Otra» para evitar un análisis de escena adicional.

| Versión y ruta | Prefill | Generación | Proyección | Resultado |
| --- | ---: | ---: | ---: | --- |
| #520, galería, ruta cognitiva | 127,8 s | 0 s | CPU (sin desglose) | Timeout, 2219 tokens |
| #523, galería, ruta directa | 138,1 s | 0 s | CPU (sin desglose) | Timeout, 275 tokens |
| #523, pregunta normal en chat | 156,0 s | 0 s | CPU (sin desglose) | Timeout, 257 tokens |
| **#524, galería, ruta directa** | **2,9 s** | **1,5 s** | **2,5 s Adreno** | **Figuras, colores y N7 correctos; 32 tokens de salida** |
| **#524, pregunta normal en chat** | **2,5 s** | **4,7 s** | **2,2 s Adreno** | **Figuras, colores y N7 correctos; añadió caracteres dudosos inexistentes** |

La decodificación de embeddings multimedia fue 0,1 s en ambos ensayos #524. Las medidas son de inferencia nativa; no incluyen la descarga, el arranque en frío o la carga inicial de los artefactos. No son un benchmark universal de todos los modelos ni de todas las imágenes.

#524 se fusionó tras las comprobaciones Android/nativas, memoria, Windows y contenedores;
APK normal de `984b0170d3cb7fea6ca5b4596c10dd3337c34c8c` instalado conservando los datos.
SHA-256 del APK instalado: `f4469d4967d3b8be98eb23c4d5ac1073d13b49b935e1940c7c6d984cc638d5f4`.
Se comprobó el tamaño y hash del mmproj E2B y se conservó el archivo de habilidades inductivas.

**Conclusión:** el bloqueo visual se resolvió en las dos rutas probadas con E2B. La exactitud visual no es perfecta; una inferencia no acredita todos los escenarios.

## 5. Qué queda por demostrar

- E4B y entrada de audio: mmproj compatible según catálogo, pero no se afirma inferencia real validada en estas rutas hasta probarla.
- Visión sobre imágenes públicas en investigación: las rutas de anclaje de consultas y análisis visual público local se integraron en [#525](https://github.com/bryanstevenriverabejarano-svg/Convert/pull/525) y [#526](https://github.com/bryanstevenriverabejarano-svg/Convert/pull/526); CI aprobada, retest de conjunto en Galaxy pendiente a la hora de este documento. Separar observaciones de citas textuales y no afirmar que se vio lo que solo se leyó.
- Distinción de foto temporal local frente a archivo de recuerdos; guardar e identificar solo con decisión explícita del usuario.
- Planificación, razonamiento bajo incertidumbre, selección de herramientas y transferencia: medir en problemas inéditos, no codificar respuestas.

Referencias de cambios: [#522 descarga E2B y compañeros](https://github.com/bryanstevenriverabejarano-svg/Convert/pull/522),
[#523 ruta visual directa](https://github.com/bryanstevenriverabejarano-svg/Convert/pull/523),
[#524 proyector Adreno y métricas](https://github.com/bryanstevenriverabejarano-svg/Convert/pull/524).
