package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
public class BabelBodyVersionTest {
    @Test public void look01MigrationPreservesPreviousLookAndOtherChoices() {
        assertEquals(AvatarBodyVersions.BABEL_LOOK, AvatarBodyVersions.resolveLookVersion(AvatarBodyVersions.BABEL,false));
        assertEquals(AvatarBodyVersions.BABEL, AvatarBodyVersions.resolveLookVersion(AvatarBodyVersions.BABEL,true));
        assertEquals(AvatarBodyVersions.CURRENT, AvatarBodyVersions.resolveLookVersion(AvatarBodyVersions.CURRENT,false));
        assertNotNull(AvatarBodyVersions.find(AvatarBodyVersions.BABEL_LOOK));
        assertNotNull(AvatarBodyVersions.find(AvatarBodyVersions.BABEL));
    }
    @Test public void retiredSelectionsAlwaysMigrateToCurrentBabelLook() {
        for (String retired : new String[]{AvatarBodyVersions.PREVIEW,AvatarBodyVersions.TILTED,AvatarBodyVersions.OPEN,AvatarBodyVersions.OCT26}) {
            assertNull(AvatarBodyVersions.find(retired));
            for (boolean oldMigration : new boolean[]{true,false}) {
                assertEquals(AvatarBodyVersions.BABEL_LOOK, AvatarBodyVersions.resolveInitialVersion(retired,oldMigration));
                assertEquals(AvatarBodyVersions.BABEL_LOOK, AvatarBodyVersions.resolveLookVersion(retired,oldMigration));
            }
        }
        for (String retained : new String[]{AvatarBodyVersions.CURRENT,AvatarBodyVersions.V1,AvatarBodyVersions.BABEL,AvatarBodyVersions.BABEL_LOOK}) {
            assertNotNull(AvatarBodyVersions.find(retained));
            assertEquals(retained, AvatarBodyVersions.resolveInitialVersion(retained,true));
        }
        assertEquals(AvatarBodyVersions.CURRENT,AvatarBodyVersions.resolveInitialVersion("unknown",true));
        assertEquals(4,AvatarBodyVersions.all().size());
    }
}
