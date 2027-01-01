package salve.avatar;
import org.junit.Test;
import static org.junit.Assert.*;
public class BabelBodyVersionTest {
    @Test public void previewMigrationIsOneTimeAndOtherBodiesArePreserved() {
        assertEquals(AvatarBodyVersions.BABEL, AvatarBodyVersions.resolveInitialVersion(AvatarBodyVersions.PREVIEW,false));
        assertEquals(AvatarBodyVersions.PREVIEW, AvatarBodyVersions.resolveInitialVersion(AvatarBodyVersions.PREVIEW,true));
        assertEquals(AvatarBodyVersions.CURRENT, AvatarBodyVersions.resolveInitialVersion(AvatarBodyVersions.CURRENT,false));
        assertEquals(AvatarBodyVersions.V1, AvatarBodyVersions.resolveInitialVersion(AvatarBodyVersions.V1,false));
        assertEquals(AvatarBodyVersions.BABEL, AvatarBodyVersions.resolveInitialVersion(AvatarBodyVersions.BABEL,true));
        assertNotNull(AvatarBodyVersions.find(AvatarBodyVersions.BABEL));
    }
}
