package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleCallback;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeWebViewClient;
import com.getcapacitor.plugin.CapacitorCookies;
import com.getcapacitor.plugin.CapacitorHttp;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
        shell.openSitePage("");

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

    @Test
    public void thirdPartyCookiesAreOff() {
        assertFalse(shell.onMain(() -> CookieManager.getInstance().acceptThirdPartyCookies(shell.webView())));
        // Capacitor switches them on before the shell loads, so lockDown has to switch them off.
        assertFalse(shell.onMain(() -> {
            CookieManager.getInstance().setAcceptThirdPartyCookies(shell.webView(), true);
            RaptShellPlugin.lockDown(shell.webView());
            return CookieManager.getInstance().acceptThirdPartyCookies(shell.webView());
        }));
    }

    /**
     * The page talks to Capacitor's three built-in plugins the way its own script would. The shell's
     * empty ones do nothing with it.
     */
    @Test
    public void thePageCannotCallCapacitorsBuiltInPlugins() throws InterruptedException {
        final Bridge bridge = shell.activity().getBridge();
        final String folder = bridge.getServerBasePath();
        openPluginPage();

        callPlugins("first");
        awaitHandled(bridge, "first");

        assertEquals("\"first-end\"", shell.evaluate("Object.keys(window.replies).filter(id => id.startsWith('first-')).join()"));
        assertEquals(folder, bridge.getServerBasePath());
        assertEquals("SITE", shell.title());
        assertFalse(String.valueOf(CookieManager.getInstance().getCookie(DeviceShell.HOME)).contains("probe=1"));

        // The control: on a screen with Capacitor's own plugins back, the same messages are answered
        // and act. A plugin can only be registered before the screen starts.
        final ActivityLifecycleCallback restore = (screen, stage) -> {
            if (stage == Stage.CREATED && screen instanceof MainActivity) {
                final Bridge created = ((MainActivity) screen).getBridge();
                created.registerPlugin(com.getcapacitor.plugin.WebView.class);
                created.registerPlugin(CapacitorCookies.class);
                created.registerPlugin(CapacitorHttp.class);
            }
        };
        ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(restore);
        try {
            shell.launch(DeviceShell.launcher());
            shell.awaitRetryPage(1);
        } finally {
            ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(restore);
        }
        assertEquals(CapacitorCookies.class, shell.activity().getBridge().getPlugin("CapacitorCookies").getPluginClass());
        openPluginPage();

        callPlugins("again");
        shell.await(
            "Capacitor's own plugins to answer",
            () -> "true".equals(shell.evaluate("['again-path', 'again-cookie', 'again-http'].every(id => id in window.replies)"))
        );
        shell.await("the cookie", () -> String.valueOf(CookieManager.getInstance().getCookie(DeviceShell.HOME)).contains("probe=1"));
        CookieManager.getInstance().removeAllCookies(null);
    }

    @Test
    public void aFolderSavedEarlierDoesNotReplaceTheBundledPages() throws IOException {
        final File folder = new File(context.getFilesDir(), "saved-web");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        final File page = new File(folder, "offline.html");
        try (OutputStream out = new FileOutputStream(page)) {
            out.write(("<!doctype html><title>" + PROBE_TITLE + "</title>").getBytes(StandardCharsets.UTF_8));
        }
        page.deleteOnExit();
        final SharedPreferences saved = context.getSharedPreferences("CapWebViewSettings", Context.MODE_PRIVATE);
        assertTrue(saved.edit().putString("serverBasePath", folder.getAbsolutePath()).commit());

        // The same build again, which is when Capacitor would read the folder.
        shell.launch(DeviceShell.launcher());
        shell.awaitRetryPage(1);
        assertNull(saved.getString("serverBasePath", null));

        // The control: told to use it, Capacitor serves the error page from this folder.
        shell.onMain(() -> {
            shell.activity().getBridge().setServerBasePath(folder.getAbsolutePath());
            return null;
        });
        shell.await("the saved folder's page", () -> PROBE_TITLE.equals(shell.title()));
    }

    /** A page of the site that notes the outcome of each call it gets an answer for. */
    private void openPluginPage() {
        shell.openSitePage("");
        shell.evaluate("window.replies = {}; window.androidBridge.addEventListener('message', event => { "
            + "const reply = JSON.parse(event.data); window.replies[reply.callbackId] = reply.success; }); 0");
        // Capacitor notes where to answer only after it has handed a message over, so the first
        // answer of a new screen can go elsewhere. This one is for that and is never awaited.
        send("prime", "NoSuchPlugin", "run", "{}");
    }

    /** One call to each plugin, then one to a plugin that does not exist, which is always answered. */
    private void callPlugins(String round) {
        send(round + "-path", "WebView", "getServerBasePath", "{}");
        send(round + "-save", "WebView", "persistServerBasePath", "{}");
        send(round + "-cookie", "CapacitorCookies", "setCookie", "{url: 'https://raptcards.com', key: 'probe', value: '1'}");
        send(round + "-http", "CapacitorHttp", "get", "{url: 'https://127.0.0.1:9/'}");
        if (round.equals("first")) {
            // Moving the folder reloads the page, so the control round leaves it out.
            send(round + "-move", "WebView", "setServerBasePath", "{path: '/'}");
        }
        send(round + "-end", "NoSuchPlugin", "run", "{}");
    }

    private void send(String id, String plugin, String method, String options) {
        shell.evaluate("window.androidBridge.postMessage(JSON.stringify({type: 'message', callbackId: '" + id + "', pluginId: '" + plugin
            + "', methodName: '" + method + "', options: " + options + "})); 0");
    }

    /** Messages are taken in order, and plugin methods then run one by one on the bridge's thread. */
    private void awaitHandled(Bridge bridge, String round) throws InterruptedException {
        shell.await("the last message", () -> "true".equals(shell.evaluate("'" + round + "-end' in window.replies")));
        final CountDownLatch drained = new CountDownLatch(1);
        bridge.execute(drained::countDown);
        assertTrue(drained.await(30, TimeUnit.SECONDS));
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
