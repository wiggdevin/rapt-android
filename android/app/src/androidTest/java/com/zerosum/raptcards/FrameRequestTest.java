package com.zerosum.raptcards;

import static androidx.test.espresso.intent.Intents.intending;
import static androidx.test.espresso.intent.matcher.IntentMatchers.anyIntent;
import static com.zerosum.raptcards.DeviceShell.HOME;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import androidx.test.espresso.intent.Intents;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Pages inside frames, on a real WebView. It does not ask the app to navigate a frame to an https
 * page, so the app can act only on the request, and has only the request's headers to tell a page
 * from a file a page uses. What the WebView reported with each request is written to Logcat under
 * {@code RaptRequests}.
 */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class FrameRequestTest {

    private static final String TAG = "RaptRequests";
    private static final String PAGE_LOAD_HEADER = "Upgrade-Insecure-Requests";
    private static final String OTHER = "https://other.example/";
    private static final String TOP = HOME + "frames";
    private static final String OWN = HOME + "own-frame";
    /** A page of the site, in a frame, that sends its frame to another host. */
    private static final String LEAVING = HOME + "leaving-frame";

    /** A one pixel GIF and the start of a binary glTF file. */
    private static final byte[] PIXEL = Base64.decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7", Base64.DEFAULT);
    private static final byte[] MODEL = { 'g', 'l', 'T', 'F', 2, 0, 0, 0, 12, 0, 0, 0 };

    @Rule
    public final DeviceShell shell = new DeviceShell();

    @Before
    public void openTheApp() {
        shell.launch(DeviceShell.launcher());
        shell.awaitRetryPage(1);
        Log.i(TAG, "WebView " + shell.onMain(() -> WebView.getCurrentWebViewPackage().versionName));
    }

    @Test
    public void aFrameFromAnotherHostIsRefusedAndEverythingElseLoads() {
        final List<String> foreign = Arrays.asList(
            OTHER + "iframe",
            "https://shop.raptcards.com/iframe",
            OTHER + "posted",
            OTHER + "navigated",
            OTHER + "nested",
            OTHER + "left-for"
        );
        foreign.forEach(this::servePageThatReports);
        shell.recorder().serve(OWN, "<iframe src='" + OTHER + "nested'></iframe>" + files("own"));
        shell.recorder().serve(LEAVING, "<script>location.href = '" + OTHER + "left-for';</script>");
        shell.recorder().serve(
            TOP,
            listener()
                + files("top")
                + "<iframe id='own' src='" + OWN + "'></iframe>"
                + "<iframe src='" + LEAVING + "'></iframe>"
                + "<iframe src='" + OTHER + "iframe'></iframe>"
                + "<iframe src='https://shop.raptcards.com/iframe'></iframe>"
                + "<iframe name='target'></iframe>"
                + "<form method='post' action='" + OTHER + "posted' target='target'><input name='a' value='b'></form>"
                + "<iframe id='later'></iframe>"
                + "<script>document.forms[0].submit(); document.getElementById('later').src = '" + OTHER + "navigated';</script>"
        );
        shell.load(TOP);
        try {
            awaitRequestsFor(foreign);
            // Images, a script, a stylesheet, fetches and a model, in the page and in its own frame.
            shell.await("the files from another host", () -> "true".equals(shell.evaluate(
                "(() => {"
                    + "const all = w => !!w.got && w.got.image === 1 && w.got.script === 1 && w.got.fetch === 'ok'"
                    + " && w.got.askedAsHtml === 'ok' && w.got.xhr === 'ok' && w.got.glb === 12"
                    + " && w.getComputedStyle(w.document.documentElement).getPropertyValue('--served').trim() === '1';"
                    + "return document.readyState === 'complete' && all(window) && all(document.getElementById('own').contentWindow);"
                    + "})()"
            )));
            settle();

            assertEquals("no other host's page may run", "\"\"", shell.evaluate("window.ran.join(' ')"));
            assertEquals(new HashSet<>(foreign), shell.recorder().refused.keySet());
            assertTrue(shell.recorder().frameAnswers.isEmpty());

            // The signal the app relies on: every page in a frame has the header, and none of these files.
            final Set<String> pages = new HashSet<>(foreign);
            pages.add(OWN);
            pages.add(LEAVING);
            final Set<String> loadedAsPages = new HashSet<>();
            for (WebResourceRequest request : shell.recorder().requests) {
                if (request.isForMainFrame()) {
                    continue;
                }
                final String url = request.getUrl().toString();
                assertEquals(url + " " + request.getRequestHeaders(), pages.contains(url), saysPageLoad(request));
                if (saysPageLoad(request)) {
                    loadedAsPages.add(url);
                }
            }
            assertEquals(pages, loadedAsPages);
        } finally {
            logRequests();
        }

        // The bundled page shown for a failed load still arrives.
        shell.load(DeviceShell.CARD);
        shell.awaitRetryPage(2);
    }

    @Test
    public void anObjectOrEmbedFromAnotherHostIsRefusedToo() {
        final List<String> foreign = Arrays.asList(OTHER + "object", OTHER + "embed");
        foreign.forEach(this::servePageThatReports);
        shell.recorder().serve(
            TOP,
            listener()
                + "<object data='" + OTHER + "object' type='text/html'></object>"
                + "<embed src='" + OTHER + "embed' type='text/html'>"
        );
        shell.load(TOP);
        try {
            awaitRequestsFor(foreign);
            shell.await("the page to finish", () -> "\"complete\"".equals(shell.evaluate("document.readyState")));
            settle();
            assertEquals("\"\"", shell.evaluate("window.ran.join(' ')"));
            assertEquals(new HashSet<>(foreign), shell.recorder().refused.keySet());
        } finally {
            logRequests();
        }
    }

    @Test
    public void aLinkInAFrameAimedAtTheWholePageFollowsThePagesRules() {
        Intents.init();
        try {
            intending(anyIntent()).respondWith(new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null));
            for (String target : new String[] { "_top", "_blank" }) {
                final String link = OTHER + target;
                final String frame = HOME + "link" + target;
                final String fit = "<meta name='viewport' content='width=device-width'>";
                shell.recorder().serve(frame, fit + "<a href='" + link + "' target='" + target + "' style='display:block;height:100vh'>go</a>");
                shell.recorder().serve(
                    TOP + target,
                    "<!doctype html><title>" + target + "</title>" + fit
                        + "<iframe src='" + frame + "' style='position:fixed;left:0;top:0;width:100%;height:100%;border:0'></iframe>"
                );
                shell.load(TOP + target);
                shell.await("the page with the link", () -> target.equals(shell.title())
                    && "\"complete\"".equals(shell.evaluate("document.readyState")));

                final List<Boolean> answers = shell.recorder().answers;
                final int before = answers.size();
                shell.await("a tap on the frame's " + target + " link to reach the app", () -> {
                    if (answers.size() == before) {
                        shell.tapMiddle();
                        SystemClock.sleep(1000);
                    }
                    return answers.size() > before;
                });
                // Asked as a main frame load, and sent out as the page's own link would be.
                assertTrue(link, answers.get(before));
                assertTrue(link, Intents.getIntents().stream().anyMatch(sent -> link.equals(sent.getDataString())));
            }
            assertTrue(shell.recorder().frameAnswers.isEmpty());
        } finally {
            Intents.release();
        }
    }

    /** A server's redirect is the one thing the served pages above cannot stand in for. */
    @Test
    public void theAppDoesNotSeeARedirectInsideAFrame() throws GeneralSecurityException, IOException, InterruptedException {
        final String top = HOME + "redirect";
        final String moved = HOME + "moved";
        final String landed = OTHER + "landed";
        final String direct = OTHER + "direct";
        try (LocalSite site = new LocalSite()) {
            site.page(OTHER, "<title>WARMUP</title>");
            site.page(top, listener() + "<iframe src='" + direct + "'></iframe><iframe src='" + moved + "'></iframe>");
            site.redirect(moved, landed);
            site.page(landed, "<script>top.postMessage('landed', '*')</script>");
            site.page(direct, "<script>top.postMessage('direct', '*')</script>");
            shell.recorder().trustTestServer = true;
            DeviceShell.proxyThrough(site.port());
            try {
                // The other host's certificate is accepted once, for a page of its own.
                shell.load(OTHER);
                shell.await("the test server's page", () -> "WARMUP".equals(shell.title()));
                shell.load(top);
                shell.await("the redirected frame to run", () -> "\"landed\"".equals(shell.evaluate("window.ran && window.ran.join(' ')")));
                settle();

                assertEquals("\"landed\"", shell.evaluate("window.ran.join(' ')"));
                // Neither hook heard where the redirect went.
                assertTrue(site.asked.contains(landed));
                assertFalse(shell.recorder().requests.stream().anyMatch(request -> landed.equals(request.getUrl().toString())));
                assertTrue(shell.recorder().frameAnswers.isEmpty());
                // The frame aimed straight at the other host was refused before anything left the app.
                assertEquals(Integer.valueOf(403), shell.recorder().refused.get(direct));
                assertFalse(site.asked.contains(direct));
            } finally {
                logRequests();
            }
        }
    }

    /** A page that tells the top page its address once it runs. */
    private void servePageThatReports(String url) {
        shell.recorder().serve(url, "<script>top.postMessage('" + url + "', '*')</script>");
    }

    private static String listener() {
        return "<!doctype html><title>FRAMES</title><script>window.ran = []; addEventListener('message', e => ran.push(e.data));</script>";
    }

    /** Everything a page uses that is not a page, from another host. Each notes in window.got what arrived. */
    private String files(String where) {
        final String base = OTHER + where + "/";
        serve(base + "style.css", "text/css", ":root { --served: 1 }");
        serve(base + "script.js", "text/javascript", "got.script = 1");
        for (String name : new String[] { "data.txt", "asked-as-html.txt", "xhr.txt" }) {
            serve(base + name, "text/plain", "ok");
        }
        shell.recorder().serve(base + "image.gif", "image/gif", PIXEL);
        shell.recorder().serve(base + "model.glb", "model/gltf-binary", MODEL);
        return "<script>window.got = {};</script>"
            + "<link rel='stylesheet' href='" + base + "style.css'>"
            + "<img src='" + base + "image.gif' onload='got.image = this.naturalWidth'>"
            + "<script src='" + base + "script.js'></script>"
            + "<script>"
            + "const get = (name, init) => fetch('" + base + "' + name, init);"
            + "get('data.txt').then(r => r.text()).then(t => got.fetch = t);"
            + "get('asked-as-html.txt', {headers: {Accept: 'text/html'}}).then(r => r.text()).then(t => got.askedAsHtml = t);"
            + "get('model.glb').then(r => r.arrayBuffer()).then(b => got.glb = b.byteLength);"
            + "const x = new XMLHttpRequest(); x.open('GET', '" + base + "xhr.txt'); x.onload = () => got.xhr = x.responseText; x.send();"
            + "</script>";
    }

    private void serve(String url, String type, String body) {
        shell.recorder().serve(url, type, body.getBytes(StandardCharsets.UTF_8));
    }

    private void awaitRequestsFor(List<String> urls) {
        shell.await("the frames to be asked for", () -> {
            final List<String> asked = new ArrayList<>();
            shell.recorder().requests.forEach(request -> asked.add(request.getUrl().toString()));
            return asked.containsAll(urls);
        });
    }

    /** Gives anything that was going to run another second to say so. */
    private void settle() {
        shell.evaluate("window.settled = false; setTimeout(() => window.settled = true, 1000); 0");
        shell.await("the page to settle", () -> "true".equals(shell.evaluate("window.settled")));
    }

    private static boolean saysPageLoad(WebResourceRequest request) {
        return request.getRequestHeaders().keySet().stream().anyMatch(PAGE_LOAD_HEADER::equalsIgnoreCase);
    }

    private void logRequests() {
        for (WebResourceRequest request : shell.recorder().requests) {
            Log.i(
                TAG,
                request.getMethod() + " " + request.getUrl() + " mainFrame=" + request.isForMainFrame()
                    + " answered=" + shell.recorder().refused.getOrDefault(request.getUrl().toString(), 0)
                    + " headers=" + new TreeMap<>(request.getRequestHeaders())
            );
        }
    }
}
