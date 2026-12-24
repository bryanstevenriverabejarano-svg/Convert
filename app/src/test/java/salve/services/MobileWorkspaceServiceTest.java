package salve.services;
import android.app.Application;
import android.content.Intent;
import android.os.*;
import android.webkit.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadows.ShadowSettings;
import salve.core.devicecontrol.BrowserRecovery;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=28, application=Application.class)
public class MobileWorkspaceServiceTest {
    private ServiceController<MobileWorkspaceService> controller;
    private MobileWorkspaceService service;
    private boolean destroyed;
    private salve.core.identity.IdentityManager identity;
    private static void resetIdentityFixture() throws Exception {
        java.lang.reflect.Field singleton = salve.core.identity.IdentityManager.class.getDeclaredField("instance");
        singleton.setAccessible(true);
        singleton.set(null, null);
    }
    @Before public void setup() throws Exception {
        resetIdentityFixture();
        identity = salve.core.identity.IdentityManager.get(RuntimeEnvironment.getApplication());
        if (salve.core.identity.IdentityManager.now() <= 0)
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(1));
        assertTrue("simulated owner callback", identity.session().onBiometricSuccess(
                salve.core.identity.IdentityManager.now(), identity.session().generation()));
        assertTrue("owner fixture must be verified before opening the private panel", identity.privateAccess());
        ShadowSettings.setCanDrawOverlays(true);
        controller = Robolectric.buildService(MobileWorkspaceService.class).create(); service = controller.get();
        service.onStartCommand(new Intent(), 0, 1);
        assertNotNull("verified owner should have a browser before each test", field("web"));
    }
    @After public void cleanup() throws Exception {
        try { if (controller != null && !destroyed) controller.destroy(); }
        finally {
            if (identity != null) identity.session().onNotCreator();
            resetIdentityFixture();
            ShadowSettings.setCanDrawOverlays(false);
        }
    }
    private Object field(String name) throws Exception {
        java.lang.reflect.Field field = MobileWorkspaceService.class.getDeclaredField(name); field.setAccessible(true); return field.get(service);
    }
    @Test public void browserHasNoLocalFileAccessAndClosingStopsRecovery() throws Exception {
        WebView web = (WebView)field("web"); assertNotNull(web);
        assertTrue(web.getSettings().getJavaScriptEnabled());
        assertFalse(web.getSettings().getAllowFileAccess()); assertFalse(web.getSettings().getAllowContentAccess());
        BrowserRecovery recovery = (BrowserRecovery)field("recovery"); recovery.begin("https://www.google.com/", false, 100);
        controller.destroy(); destroyed = true;
        assertEquals(BrowserRecovery.State.PAUSED, recovery.state()); assertNull(field("web"));
    }
    @Test public void webFormsNeverResubmitAutomatically() throws Exception {
        WebView web = (WebView)field("web"); WebViewClient client = shadowOf(web).getWebViewClient();
        boolean[] called = new boolean[2]; Handler handler = new Handler(Looper.getMainLooper());
        client.onFormResubmission(web, Message.obtain(handler, () -> called[0] = true), Message.obtain(handler, () -> called[1] = true));
        shadowOf(Looper.getMainLooper()).idle(); assertTrue(called[0]); assertFalse(called[1]);
        assertEquals(BrowserRecovery.State.PAUSED, ((BrowserRecovery)field("recovery")).state());
    }
    @Test public void revocationDestroysTheBrowserAndPausesRecovery() throws Exception {
        assertNotNull(field("web"));
        identity.session().onNotCreator();
        assertFalse(identity.privateAccess());
        // Drive the actual scheduled guard without a URL load or network I/O.
        java.lang.reflect.Method tick = MobileWorkspaceService.class.getDeclaredMethod("tick");
        tick.setAccessible(true);
        tick.invoke(service);
        assertNull(field("web"));
        assertEquals(BrowserRecovery.State.PAUSED, ((BrowserRecovery) field("recovery")).state());
    }
    @Test public void rendererDeathRemovesWebViewWithoutRecoveryLoop() throws Exception {
        WebView web = (WebView)field("web"); assertTrue(shadowOf(web).getWebViewClient().onRenderProcessGone(web, null));
        assertNull(field("web")); assertEquals(BrowserRecovery.State.PAUSED, ((BrowserRecovery)field("recovery")).state());
    }
    @Test public void revokedOwnerCannotNavigateBeforeScheduledTick() throws Exception {
        WebView web=(WebView)field("web");
        WebViewClient client=shadowOf(web).getWebViewClient();
        WebResourceRequest request=new WebResourceRequest() {
            public android.net.Uri getUrl(){return android.net.Uri.parse("https://www.google.com/");}
            public boolean isForMainFrame(){return true;}
            public boolean isRedirect(){return false;}
            public boolean hasGesture(){return false;}
            public String getMethod(){return "GET";}
            public java.util.Map<String,String> getRequestHeaders(){return java.util.Collections.emptyMap();}
        };
        identity.session().onNotCreator();
        assertFalse(identity.privateAccess());
        // Direct fake callbacks only: no loadUrl, DNS, HTTP or browser interaction.
        assertTrue(client.shouldOverrideUrlLoading(web,request));
        assertNotNull(client.shouldInterceptRequest(web,request));
    }
}
