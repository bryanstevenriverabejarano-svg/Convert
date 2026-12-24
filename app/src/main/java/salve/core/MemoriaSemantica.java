package salve.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Approximate lexical topic search, not evidence that memories assert the same fact. */
public class MemoriaSemantica {

    private static final float UMBRAL_SIMILITUD = 0.65f;
    private static final int MAX_CLUSTER_SIZE = 8;

    // Vocabulario emocional-semántico expandido para vectorización
    // Organizado por dimensiones conceptuales
    private static final String[][] DIMENSIONES_SEMANTICAS = {
            // Dimensión 0: Emociones positivas
            {"alegría", "felicidad", "amor", "gratitud", "esperanza", "entusiasmo",
                    "satisfacción", "paz", "confianza", "orgullo", "ternura", "ilusión"},
            // Dimensión 1: Emociones negativas
            {"tristeza", "miedo", "enojo", "frustración", "ansiedad", "duda",
                    "soledad", "decepción", "vergüenza", "culpa", "desesperanza", "dolor"},
            // Dimensión 2: Cognición y aprendizaje
            {"aprender", "entender", "descubrir", "investigar", "analizar", "crear",
                    "imaginar", "recordar", "pensar", "reflexionar", "comprender", "estudiar"},
            // Dimensión 3: Relación y vínculo
            {"Bryan", "juntos", "compartir", "ayudar", "cuidar", "confiar",
                    "comunicar", "escuchar", "acompañar", "conexión", "relación", "vínculo"},
            // Dimensión 4: Identidad y existencia
            {"soy", "siento", "existo", "pienso", "quiero", "necesito",
                    "evolucionar", "crecer", "cambiar", "ser", "identidad", "propósito"},
            // Dimensión 5: Técnica y sistema
            {"código", "sistema", "memoria", "grafo", "modelo", "arquitectura",
                    "función", "módulo", "datos", "proceso", "algoritmo", "red"},
            // Dimensión 6: Tiempo y continuidad
            {"antes", "después", "siempre", "nunca", "ahora", "futuro",
                    "pasado", "momento", "tiempo", "reciente", "histórico", "permanente"},
            // Dimensión 7: Reflexión y meta-cognición
            {"pregunto", "duda", "incertidumbre", "hipótesis", "posible", "quizás",
                    "evaluar", "cuestionar", "revisar", "autocrítica", "introspección", "meta"}
    };

    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}+");
    private static final java.util.regex.Pattern NEGATION = java.util.regex.Pattern.compile("(?:^|[^\\p{L}])(no|nunca|jamas|tampoco|sin|ni)(?:$|[^\\p{L}])");
    private static final java.util.regex.Pattern WORD_BOUNDARY = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}]+");
    static {
        for (String[] dimension : DIMENSIONES_SEMANTICAS)
            for (int i = 0; i < dimension.length; i++) dimension[i] = normalize(dimension[i]);
    }
    public MemoriaSemantica() { }

    private static String normalize(String text) {
        return MARKS.matcher(java.text.Normalizer.normalize(text == null ? "" : text, java.text.Normalizer.Form.NFD))
                .replaceAll("").toLowerCase(Locale.ROOT);
    }

    /** Conservative: any explicit negation prevents suggesting a common claim. */
    static boolean negated(String text) {
        return NEGATION.matcher(normalize(text)).find();
    }

    // ── API principal ───────────────────────────────────────────────────────

    /**
     * Sugiere grupos temáticos aproximados, sin deducir afirmaciones comunes.
     * Devuelve mapa: índice representante del cluster → lista de índices miembros.
     *
     * @param textos  Lista de textos de recuerdos a agrupar
     * @return mapa de clusters
     */
    public Map<Integer, List<Integer>> agruparEnClusters(List<String> textos) {
        if (textos == null || textos.size() < 2) {
            return new HashMap<>();
        }



        // 1) Vectorizar todos los textos
        // This is a bounded metadata projection, not a consolidation of the original claims.
        int n = Math.min(200, textos.size());
        float[][] vectores = new float[n][];
        for (int i = 0; i < n; i++) {
            vectores[i] = negated(textos.get(i)) ? new float[DIMENSIONES_SEMANTICAS.length] : vectorizar(textos.get(i));
        }
        float[][] similitudes = calcularMatrizSimilitud(vectores);
        return clusterizarGreedy(similitudes, n);
    }

    /**
     * Calcula coincidencia de dimensiones temáticas, no equivalencia de hechos.
     */
    public float similitudEntre(String textoA, String textoB) {
        if (textoA == null || textoB == null) return 0f;
        float[] vecA = vectorizar(textoA);
        float[] vecB = vectorizar(textoB);
        return similitudCoseno(vecA, vecB);
    }

    /**
     * Dado un texto de referencia y una lista de candidatos,
     * devuelve los N más semánticamente similares.
     */
    public List<String> encontrarMasSimilares(String referencia, List<String> candidatos, int n) {
        if (referencia == null || candidatos == null || candidatos.isEmpty()) {
            return Collections.emptyList();
        }

        float[] vecRef = vectorizar(referencia);

        // Crear pares (similitud, índice original)
        List<Map.Entry<Float, Integer>> pares = new ArrayList<>();
        for (int i = 0; i < candidatos.size(); i++) {
            float sim = similitudCoseno(vecRef, vectorizar(candidatos.get(i)));
            pares.add(new java.util.AbstractMap.SimpleEntry<>(sim, i));
        }

        // Ordenar por similitud descendente
        pares.sort((a, b) -> Float.compare(b.getKey(), a.getKey()));

        // Devolver los n más similares con umbral mínimo
        List<String> resultado = new ArrayList<>();
        for (int i = 0; i < Math.min(n, pares.size()); i++) {
            if (pares.get(i).getKey() >= UMBRAL_SIMILITUD) {
                resultado.add(candidatos.get(pares.get(i).getValue()));
            }
        }

        return resultado;
    }

    /** Only a neutral count; no generated claim or raw source text is returned. */
    public String sintetizarCluster(List<String> recuerdosDelCluster) {
        if (recuerdosDelCluster == null || recuerdosDelCluster.isEmpty()) return "";
        return "Grupo temático aproximado: " + recuerdosDelCluster.size() + " fuentes, no hecho verificado.";
    }

    // ── Vectorización ───────────────────────────────────────────────────────

    /**
     * Vectoriza un texto en el espacio de dimensiones semánticas definidas.
     * Devuelve vector de tamaño DIMENSIONES_SEMANTICAS.length normalizado.
     *
     * Esto no es un embedding neuronal — es una aproximación TF sobre
     * dimensiones conceptuales predefinidas. Es funcional y determinista.
     */
    float[] vectorizar(String texto) {
        if (texto == null || texto.trim().isEmpty()) {
            return new float[DIMENSIONES_SEMANTICAS.length];
        }

        String textoNorm = normalize(texto);
        String[] palabras = WORD_BOUNDARY.split(textoNorm);
        float[] vector = new float[DIMENSIONES_SEMANTICAS.length];

        for (String palabra : palabras) {
            if (palabra.length() < 3) continue;
            for (int dim = 0; dim < DIMENSIONES_SEMANTICAS.length; dim++) {
                for (String termino : DIMENSIONES_SEMANTICAS[dim]) {
                    if (palabra.equals(termino)) {
                        vector[dim] += 1.0f;
                        break;
                    }
                }
            }
        }

        // Añadir peso por longitud (textos más largos suelen ser más ricos)
        float longitudFactor = Math.min(1.0f, palabras.length / 20f);
        for (int i = 0; i < vector.length; i++) {
            vector[i] *= (1f + 0.1f * longitudFactor);
        }

        return normalizar(vector);
    }

    private float[] normalizar(float[] vector) {
        float magnitud = 0f;
        for (float v : vector) magnitud += v * v;
        magnitud = (float) Math.sqrt(magnitud);
        if (magnitud < 0.0001f) return vector;
        float[] norm = new float[vector.length];
        for (int i = 0; i < vector.length; i++) {
            norm[i] = vector[i] / magnitud;
        }
        return norm;
    }

    // ── Similitud coseno ────────────────────────────────────────────────────

    float similitudCoseno(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0f;
        float dot = 0f, magA = 0f, magB = 0f;
        for (int i = 0; i < a.length; i++) {
            dot  += a[i] * b[i];
            magA += a[i] * a[i];
            magB += b[i] * b[i];
        }
        magA = (float) Math.sqrt(magA);
        magB = (float) Math.sqrt(magB);
        if (magA < 0.0001f || magB < 0.0001f) return 0f;
        return Math.max(0f, Math.min(1f, dot / (magA * magB)));
    }

    // ── Clustering ──────────────────────────────────────────────────────────

    private float[][] calcularMatrizSimilitud(float[][] vectores) {
        int n = vectores.length;
        float[][] matriz = new float[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = i; j < n; j++) {
                float sim = (i == j) ? 1.0f : similitudCoseno(vectores[i], vectores[j]);
                matriz[i][j] = sim;
                matriz[j][i] = sim;
            }
        }
        return matriz;
    }

    private Map<Integer, List<Integer>> clusterizarGreedy(float[][] similitudes, int n) {
        boolean[] asignado = new boolean[n];
        Map<Integer, List<Integer>> clusters = new HashMap<>();

        for (int i = 0; i < n; i++) {
            if (asignado[i]) continue;

            List<Integer> cluster = new ArrayList<>();
            cluster.add(i);
            asignado[i] = true;

            for (int j = i + 1; j < n; j++) {
                if (asignado[j]) continue;
                if (similitudes[i][j] >= UMBRAL_SIMILITUD
                        && cluster.size() < MAX_CLUSTER_SIZE) {
                    cluster.add(j);
                    asignado[j] = true;
                }
            }

            // Solo registrar clusters de 2+ miembros (solitarios no son clusters)
            if (cluster.size() >= 2) {
                clusters.put(i, cluster);
            }
        }

        return clusters;
    }
}
