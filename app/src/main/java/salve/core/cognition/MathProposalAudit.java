package salve.core.cognition;

import salve.core.autonomy.ParallelScheduleGrounding;

/** Observes validated model requests without creating a cognition dependency in the solver. */
public final class MathProposalAudit {
    private MathProposalAudit() {}
    /** Observe the raw model output only through a strict, data-only tool envelope. */
    public static String auditModelAttempt(ParallelScheduleGrounding.Interpretation frame,String raw){
        if(frame==null)return "Sin problema matemático explícito fundamentado.";
        try{
            CognitiveReply reply=CognitiveReply.parse(raw);
            if(!"SOLVE_CHALLENGE".equals(reply.name))return "El modelo no propuso SOLVE_CHALLENGE en esta inferencia.";
            if(reply.arguments==null||!reply.arguments.has("challenge")||!reply.arguments.get("challenge").isJsonObject())
                return "El modelo propuso el reto sin una entrada estructurada utilizable.";
            return ParallelScheduleGrounding.checkProposal(frame,reply.arguments.getAsJsonObject("challenge")).audit;
        }catch(RuntimeException invalid){
            return "La inferencia no devolvió una propuesta matemática con contrato válido. No se conserva texto libre.";
        }
    }

}
