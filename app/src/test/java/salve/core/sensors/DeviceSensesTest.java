package salve.core.sensors;

import static org.junit.Assert.*;
import org.junit.Test;

/** Sus sentidos físicos: se ofrecen solo si el turno pregunta por algo medible y nunca inventan lecturas. */
public class DeviceSensesTest {
    @Test public void offeredOnlyWhenTheTurnAsksForSomethingThePhoneCanMeasure() {
        assertTrue(DeviceSenses.offered("¿Cuánta batería te queda?"));
        assertTrue(DeviceSenses.offered("Salve, ¿hay luz donde estamos?"));
        assertTrue(DeviceSenses.offered("¿Hacia dónde apunto ahora?"));
        assertTrue(DeviceSenses.offered("¿A qué altitud estamos?"));
        assertTrue(DeviceSenses.offered("¿Qué sensores tienes?"));
        assertTrue(DeviceSenses.offered("¿Cómo está el móvil?"));
        assertTrue(DeviceSenses.offered("¿Me estoy moviendo?"));
        assertFalse(DeviceSenses.offered("Cuéntame un cuento"));
        assertFalse(DeviceSenses.offered("¿Qué temperatura hará mañana en Vitoria?"));
        assertFalse(DeviceSenses.offered("¿Qué sientes por mí?"));
        assertFalse(DeviceSenses.offered("¿Cómo está tu memoria?"));
        assertFalse(DeviceSenses.offered(null));
        assertFalse(DeviceSenses.offered("Explícame cómo funciona una batería"));
        assertFalse(DeviceSenses.offered("No quiero que leas mi batería"));
        assertFalse(DeviceSenses.offered("Una historia donde sale la batería"));
    }

    @Test public void theGroupComesOnlyFromTheQuestion() {
        assertEquals(DeviceSenses.Group.ENERGIA, DeviceSenses.resolve("¿cuánta batería queda?", "energia"));
        assertEquals(DeviceSenses.Group.ENERGIA, DeviceSenses.resolve("¿cuánta batería queda?", "LO_QUE_SEA"));
        assertEquals(DeviceSenses.Group.ENERGIA, DeviceSenses.resolve("¿cuánta batería queda?", null));
        assertEquals(DeviceSenses.Group.ORIENTACION, DeviceSenses.resolve("¿dónde está el norte?", null));
        assertEquals(DeviceSenses.Group.ENTORNO, DeviceSenses.resolve("¿hay luz aquí?", null));
        assertEquals(DeviceSenses.Group.MOVIMIENTO, DeviceSenses.resolve("¿me estoy moviendo?", null));
        assertEquals(DeviceSenses.Group.SISTEMA, DeviceSenses.resolve("¿cuánto almacenamiento queda?", null));
        assertEquals(DeviceSenses.Group.INVENTARIO, DeviceSenses.resolve("¿qué sensores tienes?", null));
        assertEquals(DeviceSenses.Group.ENTORNO, DeviceSenses.resolve("¿qué percibes de tu entorno?", "TODO"));
        assertNull(DeviceSenses.resolve("batería y luz, por favor", "TODO"));
        assertNull(DeviceSenses.resolve("¿qué percibes?", "TODO"));
        assertNull(DeviceSenses.resolve("no consultes mi batería", "ENERGIA"));
        assertEquals(DeviceSenses.Group.TODO, DeviceSenses.resolve("mide todos los grupos de sensores", "ENERGIA"));
        assertNull(DeviceSenses.resolve("mide todos los sensores", "TODO"));
        assertEquals(DeviceSenses.Group.ENERGIA, DeviceSenses.resolve("¿cuánta batería queda?", "TODO"));
    }

    @Test public void earlyCompassSampleSurvivesAvailabilityPublication() {
        DeviceSenses.Perception p = new DeviceSenses.Perception();
        p.headingPresent(true);
        p.heading(true, 90f);
        p.headingPresent(true);
        p.heading(true, Float.NaN);
        assertTrue(p.render(DeviceSenses.Group.ORIENTACION).contains("Rumbo: 90°"));
        p.headingPresent(false);
        assertFalse(p.observation(DeviceSenses.Group.ORIENTACION).measured);
    }

    @Test public void availabilityAndDenialAreNotRealReadings() {
        DeviceSenses.Perception p = new DeviceSenses.Perception();
        p.present(DeviceSenses.Kind.LIGHT, true);
        p.sample(DeviceSenses.Kind.LIGHT, new float[]{Float.POSITIVE_INFINITY});
        assertFalse(p.observation(DeviceSenses.Group.ENTORNO).measured);
        p.notice(DeviceSenses.Group.ENERGIA, "Android no entregó su estado.");
        assertTrue(p.observation(DeviceSenses.Group.ENERGIA).receipt().startsWith("PERCEPCION_SIN_LECTURA"));
        assertTrue(DeviceSenses.Observation.denied("cerrada").receipt().startsWith("PERCEPCION_DENEGADA"));
        p.fact(DeviceSenses.Group.ENERGIA, "Batería: 82 %");
        assertTrue(p.observation(DeviceSenses.Group.ENERGIA).receipt().startsWith("PERCEPCION_REAL"));
        assertFalse(p.observation(DeviceSenses.Group.ENTORNO).measured);
        assertFalse(p.observation(DeviceSenses.Group.ENTORNO).text.contains("82"));
    }

    @Test public void unknownBatteryStatusIsNotDischarging() {
        assertEquals("descargándose", DeviceSenses.batteryCharge(3));
        assertEquals("sin cargar", DeviceSenses.batteryCharge(4));
        assertEquals("estado de carga desconocido", DeviceSenses.batteryCharge(1));
        assertEquals("estado de carga desconocido", DeviceSenses.batteryCharge(-1));
    }

    @Test public void captureWindowRejectsEarlyFutureExpiredAndRevokedSamples() {
        java.util.concurrent.atomic.AtomicBoolean owner = new java.util.concurrent.atomic.AtomicBoolean(true);
        DeviceSenses.CaptureWindow window = new DeviceSenses.CaptureWindow(100L, 50L, owner::get);
        assertFalse(window.accepts(99L, 120L));
        assertFalse(window.accepts(125L, 120L));
        assertTrue(window.accepts(110L, 120L));
        owner.set(false);
        assertFalse(window.accepts(120L, 121L));
        owner.set(true);
        assertFalse(window.accepts(125L, 130L));
        window = new DeviceSenses.CaptureWindow(100L, 50L, owner::get);
        assertFalse(window.active(151L));
        assertFalse(window.active(130L));
        window = new DeviceSenses.CaptureWindow(100L, 50L, owner::get);
        window.cancel();
        assertFalse(window.accepts(110L, 120L));
    }

    @Test public void energyScopeNeverAuthorizesAnotherSensorGroup() {
        DeviceSenses.Group authorized = DeviceSenses.resolve("¿Cuánta batería tengo?", "TODO");
        assertEquals(DeviceSenses.Group.ENERGIA, authorized);
        int physical = 0;
        for (DeviceSenses.Kind kind : DeviceSenses.Kind.values())
            if (authorized == DeviceSenses.Group.TODO || authorized == kind.group) physical++;
        assertEquals(0, physical);
        assertNotEquals(DeviceSenses.Group.SISTEMA, authorized);
        assertNotEquals(DeviceSenses.Group.INVENTARIO, authorized);
    }

    @Test public void everySensorKindMapsToItsAndroidTypeOnce() {
        java.util.Set<Integer> types = new java.util.HashSet<>();
        for (DeviceSenses.Kind kind : DeviceSenses.Kind.values()) {
            assertTrue(kind.name(), types.add(kind.type));
            assertSame(kind, DeviceSenses.Kind.of(kind.type));
        }
        assertNull(DeviceSenses.Kind.of(9999));
    }

    @Test public void readingsAreInterpretedWithUnitsAndMissingOnesAreSaidSo() {
        DeviceSenses.Perception p = new DeviceSenses.Perception();
        p.present(DeviceSenses.Kind.LIGHT, true);
        p.sample(DeviceSenses.Kind.LIGHT, new float[]{3f});
        p.present(DeviceSenses.Kind.PRESSURE, true);
        p.sample(DeviceSenses.Kind.PRESSURE, new float[]{951f});
        p.present(DeviceSenses.Kind.PROXIMITY, true);          // presente pero sin muestra
        p.present(DeviceSenses.Kind.AMBIENT_TEMPERATURE, false); // este teléfono no lo tiene
        p.present(DeviceSenses.Kind.HUMIDITY, true);
        p.sample(DeviceSenses.Kind.HUMIDITY, new float[]{Float.NaN}); // lectura inválida: no cuenta
        String text = p.render(DeviceSenses.Group.ENTORNO);
        assertTrue(text, text.startsWith("ENTORNO: "));
        assertTrue(text, text.contains("Luz: 3.0 lux (a oscuras)."));
        assertTrue(text, text.contains("Presión atmosférica: 951 hPa"));
        assertTrue(text, text.contains("Proximidad: sin lectura en esta ráfaga."));
        assertTrue(text, text.contains("Temperatura ambiente: no disponible en este teléfono."));
        assertTrue(text, text.contains("Humedad relativa: sin lectura en esta ráfaga."));
        assertFalse(p.has(DeviceSenses.Kind.HUMIDITY));
        // En el resumen completo no se enumeran los sensores que no existen.
        assertFalse(p.render(DeviceSenses.Group.TODO).contains("no disponible en este teléfono"));
        assertFalse("un grupo no pedido no aparece", text.contains("MOVIMIENTO"));
    }

    @Test public void movementPostureAndCompassAreDescribedFromTheVectors() {
        DeviceSenses.Perception p = new DeviceSenses.Perception();
        p.present(DeviceSenses.Kind.LINEAR_ACCELERATION, true);
        p.sample(DeviceSenses.Kind.LINEAR_ACCELERATION, new float[]{.05f, .02f, .01f});
        p.present(DeviceSenses.Kind.GYROSCOPE, true);
        p.sample(DeviceSenses.Kind.GYROSCOPE, new float[]{0f, 2f, 0f});
        p.present(DeviceSenses.Kind.GRAVITY, true);
        p.sample(DeviceSenses.Kind.GRAVITY, new float[]{0f, 0f, 9.81f});
        p.heading(true, -90f);
        String all = p.render(DeviceSenses.Group.TODO);
        assertTrue(all, all.contains("aceleración propia baja"));
        assertTrue(all, all.contains("girando rápido"));
        assertTrue(all, all.contains("tumbado boca arriba"));
        assertTrue(all, all.contains("Rumbo: 270° (oeste)"));
        assertEquals("en vertical", DeviceSenses.posture(0f, 9.8f, 0f));
        assertEquals("tumbado boca abajo (pantalla hacia el suelo)", DeviceSenses.posture(0f, 0f, -9.8f));
        assertTrue(DeviceSenses.posture(9.8f, 0f, 0f).startsWith("apaisado"));
        assertEquals("inclinado, como en la mano", DeviceSenses.posture(3f, 6f, 7f));
        assertEquals("norte", DeviceSenses.compass(359f));
        assertEquals("sureste", DeviceSenses.compass(135f));
        assertEquals("pleno sol", DeviceSenses.light(60000f));
        assertEquals("movimiento brusco", DeviceSenses.movement(4f));
    }

    @Test public void barometerGivesAPlausibleAltitude() {
        assertEquals(0f, DeviceSenses.altitudeMeters(1013.25f), .5f);
        // Unos 951 hPa corresponden a ~530 m con atmósfera estándar.
        assertEquals(530f, DeviceSenses.altitudeMeters(951f), 15f);
        assertTrue(Float.isNaN(DeviceSenses.altitudeMeters(0f)));
    }

    @Test public void systemFactsAndInventoryAreReportedAsMeasured() {
        DeviceSenses.Perception p = new DeviceSenses.Perception();
        p.fact(DeviceSenses.Group.ENERGIA, "Batería: 82 % (descargándose, sin enchufar).");
        p.fact(DeviceSenses.Group.SISTEMA, "RAM libre: 4.2 de 11.3 GB.");
        p.fact(DeviceSenses.Group.SISTEMA, "  ");
        p.inventory("LSM6DSO Accelerometer");
        p.inventory("TCS3407 Light");
        assertEquals("ENERGIA: Batería: 82 % (descargándose, sin enchufar).", p.render(DeviceSenses.Group.ENERGIA));
        assertEquals("INVENTARIO: 2 sensores: LSM6DSO Accelerometer; TCS3407 Light.", p.render(DeviceSenses.Group.INVENTARIO));
        String all = p.render(DeviceSenses.Group.TODO);
        assertTrue(all, all.contains("SISTEMA: RAM libre: 4.2 de 11.3 GB."));
        assertTrue(all, all.endsWith("INVENTARIO: 2 sensores."));
        assertEquals("Sin lecturas: ningún sensor de ese grupo respondió en esta ráfaga.",
                new DeviceSenses.Perception().render(DeviceSenses.Group.MOVIMIENTO));
    }
}
