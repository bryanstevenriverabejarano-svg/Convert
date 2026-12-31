# Diario local de propuestas e ideas

Salve puede conservar una idea de su última respuesta sin convertir su contenido en un hecho, un recuerdo personal del propietario o una destreza aprendida.

- **guarda esta idea**: conserva literalmente la última respuesta del asistente, como PROPOSED. No se reconstruye el texto ni se atribuye al modelo una ejecución.
- **mis ideas**: enumera el diario y sus estados. **consulta idea ID** lee una entrada completa; el ID puede ser un prefijo inequívoco de ocho o más caracteres.
- **planifica idea ID: objetivo exacto**: registra la aprobación explícita y cambia a PLANNED. No crea ni ejecuta un plan; se sigue usando la herramienta de planes existente, con el objetivo aprobado.
- **verifica idea ID con plan ID**: únicamente vincula un plan posterior a la aprobación, con objetivo idéntico, estado final y recibos que AgentGoalVerifier vuelve a comprobar de manera independiente. Solo entonces pasa a VERIFIED_RESULT. Si el tipo de objetivo aún no tiene verificador (por ejemplo un ensayo visual), sigue PLANNED.

La conservación requiere sesión propietaria verificada desde el despacho; declaraciones de nombre, ficción, invitados y gracia de avisos de apertura no conceden acceso. La memoria pausada impide cambios. El diario es local en noBackup, reutiliza GoalFileStore con escritura atómica y no alimenta el perfil, grafo, memoria semántica, aprendizaje automático ni pCloud. No se migra ningún dato antiguo, no se reinterpreta una conversación previa como resultado. El límite inicial es 20 propuestas completas de hasta 3000 caracteres; no se borra ninguna para hacer sitio.

No se ejecuta una idea automáticamente. La verificación solo acredita el resultado del objetivo concreto enlazado, no la totalidad de la propuesta.

Si el propietario pregunta directamente por un proyecto que Salve propuso antes, consulta exclusivamente el diario: una entrada se muestra literalmente con su estado y lo pendiente; varias requieren elegir ID, cero reconoce que no consta. La conversación reciente, el perfil y las coincidencias semánticas no sustituyen esa evidencia. La recuperación no escribe ni cambia estados.
