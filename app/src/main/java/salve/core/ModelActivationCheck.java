package salve.core;

/** Measurable text and structured-output smoke checks; not a benchmark of intelligence. */
public final class ModelActivationCheck {
    private ModelActivationCheck() {}
    public static final String TEXT_PROMPT = "Escribe exactamente SALVE_OK y nada más.";
    public static final String JSON_PROMPT = "Calcula 3 + 4. Devuelve únicamente este objeto JSON con el número correcto: {\"resultado\": numero}.";
    public static boolean textPass(ModelResult result) {
        return result != null && result.isSuccess() && "SALVE_OK".equals(result.getText().trim());
    }
    public static boolean jsonPass(ModelResult result) {
        if (result == null || !result.isSuccess()) return false;
        try {
            com.google.gson.JsonObject json = salve.core.text.StrictJson.parse(result.getText(), 256).getAsJsonObject();
            return json.size() == 1 && json.get("resultado").isJsonPrimitive()
                    && json.getAsJsonPrimitive("resultado").isNumber()
                    && json.get("resultado").getAsBigDecimal().compareTo(java.math.BigDecimal.valueOf(7)) == 0;
        } catch (Exception invalid) { return false; }
    }
    /** Small end-to-end battery for a user-selected model; deterministic oracles, no private records. */
    public static String evaluate(java.util.function.Function<String,ModelResult> generate,
            java.util.function.BooleanSupplier cancelled,String name) {
        String[] prompts={TEXT_PROMPT,JSON_PROMPT,
            "Registro de prueba: la etiqueta azul contiene 23 fichas, la roja 9. Escribe solamente el número de fichas de la azul.",
            "Ordena de menor a mayor estos valores: 8, 2, 5. Responde exactamente con los números separados por comas."};
        String[] labels={"texto exacto","JSON y cálculo","recuperación literal","ordenación"};
        int passed=0, tried=0; java.util.List<Long> times=new java.util.ArrayList<>();
        StringBuilder report=new StringBuilder("Evaluación local: ").append(name).append("\n");
        for(int i=0;i<prompts.length;i++) {
            if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) break;
            ModelResult r=generate.apply(prompts[i]);
            if(r==null || r.getStatus()==ModelResult.Status.CANCELLED || cancelled.getAsBoolean()) break;
            tried++;times.add(r.getLatencyMillis());
            boolean pass=i==0?textPass(r):i==1?jsonPass(r):
                    r.isSuccess()&&(i==2?"23".equals(r.getText().trim()):"2,5,8".equals(r.getText().replaceAll("\\s+","")));
            if(pass)passed++;
            report.append(labels[i]).append(": ").append(pass?"correcto":"no comprobado").append(" · ").append(r.getLatencyMillis()).append(" ms\n");
        }
        java.util.Collections.sort(times);
        report.append("Comprobadas: ").append(passed).append("/").append(prompts.length).append("; ejecutadas: ").append(tried);
        if(!times.isEmpty()) report.append(" · p50 ").append(times.get((times.size()-1)/2)).append(" ms · p95 ").append(times.get((int)Math.ceil(times.size()*0.95)-1)).append(" ms");
        return report.toString();
    }
}
