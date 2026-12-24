package salve.core.satellite;

import static org.junit.Assert.*;

import org.junit.Test;

public class InstallRoleTest {
    @Test public void existingInstallRequiresMigrationAndVerification() {
        // Una instalación con datos previos requiere migración y verificación; no prueba identidad.
        assertEquals(InstallRole.MIGRACION_PENDIENTE,InstallRole.decide(false,true));
        assertFalse(InstallRole.decide(false, true).fullSalve());
    }

    @Test public void freshCompileHasSatellitePlaceholderRole() {
        // La etiqueta inicial no registra, vincula ni habilita ningún satélite.
        assertEquals(InstallRole.SATELITE, InstallRole.decide(false, false));
        assertFalse(InstallRole.decide(false, false).fullSalve());
    }

    @Test public void claimingOwnerExplicitlyMakesItAFullSalve() {
        assertEquals(InstallRole.DUENO, InstallRole.decide(true, false));
    }
}
