package salve.core.conversation;

import org.junit.Test;
import static org.junit.Assert.*;

public class CodeGenerationIntentTest {
    @Test public void actualEducationalQuestionDoesNotStartLegacyCodeWriter() {
        assertFalse(CodeGenerationIntent.requestsCode(
                "Sin componer una cancion, que datos minimos necesita un evento de nota MIDI para que un programa pueda tocarlo correctamente? Una frase."));
    }

    @Test public void wordsInQuestionsDescriptionsAndQuotationsAreNotOrders() {
        for (String input : new String[] {
                "¿Cómo funciona un programa de contabilidad?",
                "¿Qué necesita un programa para analizar una tabla?",
                "¿Puedes programar?",
                "¿Puedes escribir código?",
                "¿Qué significa «programa un script»?",
                "Sin programar nada, explica cómo funciona el código.",
                "No escribas código para este ejemplo.",
                "No programa una aplicación; solo describe el diseño.",
                "Me interesa aprender a programar.",
                "Habla de la programación durante una entrevista.",
                "Programa de televisión de esta noche.",
                "Escribe un código postal de Vitoria.",
                "Haz un programa para la fiesta.",
                "«Escribe código para sumar», dice el ejemplo.",
                "Salve, no programes una función."
        }) assertFalse(input, CodeGenerationIntent.requestsCode(input));
    }

    @Test public void explicitCodingTasksStillReachTheExistingWriter() {
        for (String input : new String[] {
                "Programa una función que convierta Celsius a Fahrenheit.",
                "Salve, programa un script para leer un CSV.",
                "¿Puedes programar una aplicación de prueba?",
                "Por favor, ¿podrías programar un contador?",
                "Quiero que programes una función que calcule la media.",
                "Escribe código Java para ordenar una lista.",
                "Escribe código para validar fechas.",
                "Genera un script que procese etiquetas.",
                "Crea un programa que calcule la media.",
                "Escribe un programa en Kotlin que lea números.",
                "Programa en Python un algoritmo.",
                "Programa lo siguiente: una función que valide un número.",
                "Aprende a programar.",
                "Aprende a programar en Kotlin."
        }) assertTrue(input, CodeGenerationIntent.requestsCode(input));
    }

    @Test public void ambiguousOrNonSoftwareTasksDoNotStartCodeWriter() {
        for (String input : new String[] {"programa", "programa una alarma",
                "escribe código", "programa para mañana", "", "    ", null})
            assertFalse(input, CodeGenerationIntent.requestsCode(input));
    }
}
