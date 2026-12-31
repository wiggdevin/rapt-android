package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.webkit.WebSettings;
import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeWebViewClient;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The WebView settings, objects and routes the shell turns off, checked on a real WebView. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class WebViewLockdownTest {

    private static final String PROBE_TITLE = "PROBE";

    @Rule
    public final DeviceShell shell = new DeviceShell();

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Before
    public void openTheApp() {
        shell.launch(DeviceShell.launcher());
        shell.awaitRetryPage(1);
    }

    @Test
    public void fileAndContentAccessAreOff() {
        assertFalse(shell.onMain(() -> shell.webView().getSettings().getAllowFileAccess()));
        assertFalse(shell.onMain(() -> shell.webView().getSettings().getAllowContentAccess()));
    }

    /** Android already refuses files by default at this target, so both are switched on first. */
    @Test
    public void lockDownSwitchesFileAndContentAccessOff() {
        final boolean wereOn = shell.onMain(() -> {
            final WebSettings settings = shell.webView().getSettings();
            settings.setAllowFileAccess(true);
            settings.setAllowContentAccess(true);
            final boolean on = settings.getAllowFileAccess() && settings.getAllowContentAccess();
            RaptShellPlugin.lockDown(shell.webView());
            return on;
        });
        assertTrue(wereOn);
        fileAndContentAccessAreOff();
    }

    @Test
    public void aFileAddressDoesNotLoad() throws IOException {
        final File probe = writeProbe(context.getFilesDir());
        assertRefusedUnlessAllowed(Uri.fromFile(probe).toString(), settings -> settings.setAllowFileAccess(true));
    }

    @Test
    public void aContentAddressDoesNotLoad() throws IOException {
        // The one folder the app's own FileProvider shares.
        final File probe = writeProbe(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES));
        assertRefusedUnlessAllowed(shared(probe).toString(), settings -> settings.setAllowContentAccess(true));
    }

    /** Capacitor answers these on the site's own origin, whatever the two settings above say. */
    @Test
    public void thePageCannotReadAppFilesThroughCapacitorsRoutes() throws IOException {
        final File file = writeProbe(context.getFilesDir());
        final Uri content = shared(writeProbe(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)));
        final String fileRoute = Bridge.CAPACITOR_FILE_START + file.getAbsolutePath();
        final String contentRoute = Bridge.CAPACITOR_CONTENT_START + "/" + content.getAuthority() + content.getEncodedPath();
        openAPageOnTheSitesOrigin();

        assertEquals("403 0", fetch(fileRoute));
        assertEquals("403 0", fetch(contentRoute));
        assertEquals("403 0", fetch(Bridge.CAPACITOR_HTTP_INTERCEPTOR_START + "?u=https%3A%2F%2F127.0.0.1%3A9%2F"));

        // The control: Capacitor's own client hands both files over, so the shell refused them.
        shell.onMain(() -> {
            shell.webView().setWebViewClient(new BridgeWebViewClient(shell.activity().getBridge()));
            return null;
        });
        assertEquals("200 probe", fetch(fileRoute));
        assertEquals("200 probe", fetch(contentRoute));
    }

    /**
     * A service worker's requests reach those routes without passing the app's WebViewClient. None
     * can be installed without the site, so this reads the configuration the built app runs with.
     */
    @Test
    public void serviceWorkersAreNotHandedToCapacitor() {
        assertFalse(shell.activity().getBridge().getConfig().isResolveServiceWorkerRequests());
        // A card link starts the bridge on a configuration the app builds itself.
        shell.launch(DeviceShell.viewInApp(DeviceShell.CARD));
        assertFalse(shell.activity().getBridge().getConfig().isResolveServiceWorkerRequests());
    }

    @Test
    public void capacitorsCookieAndHttpObjectsAreNotOnThePage() {
        assertEquals("\"undefined undefined\"", shell.evaluate("typeof window.CapacitorCookiesAndroidInterface + ' ' + typeof window.CapacitorHttpAndroidInterface"));
    }

    private void assertRefusedUnlessAllowed(String url, Consumer<WebSettings> allow) {
        shell.load(url);
        shell.awaitFailedLoads(url, 1);
        shell.awaitRetryPage(2);
        assertNotEquals(PROBE_TITLE, shell.title());

        // The control: with access switched on the same address loads, so the setting refused it.
        shell.onMain(() -> {
            allow.accept(shell.webView().getSettings());
            return null;
        });
        shell.load(url);
        shell.await("the probe page to load with access on", () -> PROBE_TITLE.equals(shell.title()));
    }

    /** A page the WebView treats as the site's own, without a request to the site. */
    private void openAPageOnTheSitesOrigin() {
        shell.onMain(() -> {
            shell.webView().loadDataWithBaseURL(DeviceShell.HOME, "<!doctype html><title>SITE</title>", "text/html", "utf-8", null);
            return null;
        });
        shell.await("the page on the site's origin", () -> "SITE".equals(shell.title()));
        assertEquals("\"https://raptcards.com\"", shell.evaluate("window.location.origin"));
    }

    /** What a script on the page gets back: the status, then "probe" or the length of the body. */
    private String fetch(String path) {
        shell.evaluate("window.answer = ''; fetch(" + JSONObject.quote(path) + ").then(r => r.text().then(body => "
            + "window.answer = r.status + ' ' + (body.includes('" + PROBE_TITLE + "') ? 'probe' : body.length)), "
            + "() => window.answer = 'failed'); 0");
        shell.await("an answer for " + path, () -> !"\"\"".equals(shell.evaluate("window.answer")));
        return shell.evaluate("window.answer").replace("\"", "");
    }

    private Uri shared(File probe) {
        return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", probe);
    }

    private static File writeProbe(File folder) throws IOException {
        final File probe = new File(folder, "probe.html");
        try (OutputStream out = new FileOutputStream(probe)) {
            out.write(("<!doctype html><title>" + PROBE_TITLE + "</title>").getBytes(StandardCharsets.UTF_8));
        }
        probe.deleteOnExit();
        return probe;
    }
}
