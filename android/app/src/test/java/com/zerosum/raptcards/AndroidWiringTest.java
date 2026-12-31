package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.webkit.LostConnection;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.shadows.ShadowWebView;

/** The Android half of the shell, run against Robolectric: real Intents, simulated WebView. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class AndroidWiringTest {

    private static final String CARD = "https://raptcards.com/c/SAMPLE_1";
    private static final String ORDER = "https://raptcards.com/order-status/?session_id=cs_test_SAMPLE1";
    private static final String ORDER_LOOKUP = "https://raptcards.com/order-status/";

    @Before
    public void currentWebView() {
        final PackageInfo webView = new PackageInfo();
        webView.packageName = "com.google.android.webview";
        webView.versionName = "140.0.1.2";
        ShadowWebView.setCurrentWebViewPackage(webView);
    }

    private static Intent cardIntent(String url) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setClass(RuntimeEnvironment.getApplication(), MainActivity.class);
    }

    private static WebResourceRequest request(String url, boolean mainFrame) {
        return request(url, mainFrame, Collections.emptyMap());
    }

    private static WebResourceRequest request(String url, boolean mainFrame, Map<String, String> headers) {
        return new WebResourceRequest() {
            @Override
            public Uri getUrl() {
                return Uri.parse(url);
            }

            @Override
            public boolean isForMainFrame() {
                return mainFrame;
            }

            @Override
            public boolean isRedirect() {
                return false;
            }

            @Override
            public boolean hasGesture() {
                return true;
            }

            @Override
            public String getMethod() {
                return "GET";
            }

            @Override
            public Map<String, String> getRequestHeaders() {
                return headers;
            }
        };
    }

    private static void assertOnlyValidatedParts(Intent intent, String url, String targetPackage) {
        assertNotNull(intent);
        assertEquals(Intent.ACTION_VIEW, intent.getAction());
        assertEquals(url, intent.getDataString());
        assertEquals(targetPackage, intent.getPackage());
        assertEquals(Collections.singleton(Intent.CATEGORY_BROWSABLE), intent.getCategories());
        assertNull(intent.getExtras());
        assertNull(intent.getComponent());
        assertNull(intent.getSelector());
        assertNull(intent.getType());
        assertEquals(0, intent.getFlags());
    }

    @Test
    public void browserAndViewerIntentsCarryOnlyValidatedParts() {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final ShellActions actions = new ShellActions(activity, new WebView(activity));

        actions.openBrowser("https://example.com/pay");
        assertOnlyValidatedParts(shadowOf(activity).getNextStartedActivity(), "https://example.com/pay", null);

        final SceneViewerLink link = SceneViewerLink.parse(SceneViewerLinkTest.GOOD, ModelHosts.DEFAULT);
        assertTrue(actions.openSceneViewer(link));
        assertOnlyValidatedParts(shadowOf(activity).getNextStartedActivity(), link.dataUrl, "com.google.ar.core");
    }

    @Test
    public void aMissingViewerIsReported() {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        final ShellActions actions = new ShellActions(activity, new WebView(activity));
        assertFalse(actions.openSceneViewer(SceneViewerLink.parse(SceneViewerLinkTest.GOOD, ModelHosts.DEFAULT)));
        actions.openBrowser("https://example.com/");
        assertNull(shadowOf(activity).getNextStartedActivity());
    }

    @Test
    public void aColdStartOpensTheCardOnceInALockedDownWebView() {
        final MainActivity activity = Robolectric.buildActivity(MainActivity.class, cardIntent(CARD + "?x=1#y")).setup().get();
        final WebView webView = activity.getBridge().getWebView();

        assertEquals(CARD, shadowOf(webView).getLastLoadedUrl());
        assertFalse(webView.canGoBack());
        assertNull("the raw link must be gone from the intent", activity.getIntent().getData());

        for (String name : RaptShellPlugin.REMOVED_INTERFACES) {
            assertNull(name, shadowOf(webView).getJavascriptInterface(name));
        }
        assertFalse(webView.getSettings().getAllowFileAccess());
        assertFalse(webView.getSettings().getAllowContentAccess());
        assertTrue(webView.getWebChromeClient() instanceof RaptWebChromeClient);
        assertTrue(webView.getWebViewClient() instanceof RaptWebViewClient);
    }

    @Test
    public void aCheckoutReturnOpensTheOrderWithOnlyItsSession() {
        final String order = "https://raptcards.com/order-status/?session_id=cs_test_SAMPLE1";
        final MainActivity activity = Robolectric.buildActivity(MainActivity.class, cardIntent(order + "&utm_source=mail#top")).setup().get();
        final WebView webView = activity.getBridge().getWebView();

        assertEquals(order, shadowOf(webView).getLastLoadedUrl());
        assertFalse(webView.canGoBack());
        assertNull("the raw link must be gone from the intent", activity.getIntent().getData());
        assertNull("only an old WebView gets the native screen", activity.findViewById(R.id.old_webview_screen));
        assertEquals(View.VISIBLE, webView.getVisibility());
    }

    @Test
    public void aCheckoutReturnWhileRunningWithoutASessionOpensTheLookup() {
        final ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup();
        final WebView webView = controller.get().getBridge().getWebView();
        controller.newIntent(cardIntent("https://raptcards.com/order-status/?session_id=nonsense&next=x"));
        assertEquals("https://raptcards.com/order-status/", shadowOf(webView).getLastLoadedUrl());
    }

    @Test
    public void tryAgainAndARebuiltScreenReplayOnlyWhatTheOrderRuleKeeps() {
        final String order = "https://raptcards.com/order-status/?session_id=cs_test_SAMPLE1";
        final String asked = order + "&next=x#top";
        final MainActivity activity = launchedFromTheHomeScreen();
        final WebView webView = activity.getBridge().getWebView();
        final RaptWebViewClient client = (RaptWebViewClient) webView.getWebViewClient();

        // The site's own navigation is left to the site.
        assertFalse(client.shouldOverrideUrlLoading(webView, request(asked, true)));
        client.onPageStarted(webView, asked, null);
        webView.loadUrl(activity.getBridge().getErrorUrl());

        assertEquals("kept for a rebuilt screen", order, activity.onRetainCustomNonConfigurationInstance());
        assertTrue(client.shouldOverrideUrlLoading(webView, request(RetryMemory.RETRY_LINK, true)));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(order, shadowOf(webView).getLastLoadedUrl());
    }

    @Test
    public void onlyAViewIntentCanCarryALink() {
        final Intent send = cardIntent("https://raptcards.com/order-status/?session_id=cs_test_SAMPLE1").setAction(Intent.ACTION_SEND);
        final ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, new Intent(send)).setup();
        final WebView webView = controller.get().getBridge().getWebView();
        final String home = shadowOf(webView).getLastLoadedUrl();

        assertEquals("https://raptcards.com", home);
        assertNull("the raw link must be gone from the intent", controller.get().getIntent().getData());
        controller.newIntent(new Intent(send));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(home, shadowOf(webView).getLastLoadedUrl());
    }

    private static void oldWebView() {
        final PackageInfo old = new PackageInfo();
        old.packageName = "com.google.android.webview";
        old.versionName = "80.0.0.0";
        ShadowWebView.setCurrentWebViewPackage(old);
    }

    /** For a browser and not for this app: the selector is what keeps an App Link from coming back. */
    private static void assertBrowserOnly(Intent intent, String url) {
        assertNotNull(intent);
        assertEquals(Intent.ACTION_VIEW, intent.getAction());
        assertEquals(url, intent.getDataString());
        assertEquals(Collections.singleton(Intent.CATEGORY_BROWSABLE), intent.getCategories());
        assertNull(intent.getPackage());
        assertNull(intent.getComponent());
        assertNull(intent.getExtras());
        assertEquals(0, intent.getFlags());
        final Intent selector = intent.getSelector();
        assertNotNull(selector);
        assertEquals(Intent.ACTION_VIEW, selector.getAction());
        assertEquals("https:", selector.getDataString());
        assertEquals(Collections.singleton(Intent.CATEGORY_BROWSABLE), selector.getCategories());
    }

    /** The screen is up over the error page, and its button sends exactly this address to a browser. */
    private static void assertOffersInBrowser(MainActivity activity, String url) {
        final View screen = activity.findViewById(R.id.old_webview_screen);
        assertNotNull("the old WebView screen must be up", screen);
        final WebView webView = activity.getBridge().getWebView();
        assertEquals(View.INVISIBLE, webView.getVisibility());
        assertEquals("the WebView is never sent the order", activity.getBridge().getErrorUrl(), shadowOf(webView).getLastLoadedUrl());
        screen.findViewById(R.id.old_webview_open).performClick();
        assertBrowserOnly(shadowOf(activity).getNextStartedActivity(), url);
        assertEquals(View.GONE, screen.findViewById(R.id.old_webview_no_browser).getVisibility());
    }

    @Test
    public void anOldWebViewOffersTheBrowserOnACheckoutReturn() {
        oldWebView();
        final MainActivity activity = Robolectric.buildActivity(MainActivity.class, cardIntent(ORDER + "&utm_source=mail#top")).setup().get();

        assertFalse(activity.getBridge().isMinimumWebViewInstalled());
        assertNull("the raw link must be gone from the intent", activity.getIntent().getData());
        assertOffersInBrowser(activity, ORDER);
    }

    @Test
    public void anOldWebViewOffersTheReturnToARunningAppAndTheLatestOneWins() {
        oldWebView();
        final ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup();
        assertNull("opening the app is not a checkout return", controller.get().findViewById(R.id.old_webview_screen));

        controller.newIntent(cardIntent("https://raptcards.com/order-status?session_id=nonsense&next=x"));
        final View first = controller.get().findViewById(R.id.old_webview_screen);
        assertOffersInBrowser(controller.get(), ORDER_LOOKUP);

        controller.newIntent(cardIntent(ORDER));
        assertNull("only one screen at a time", first.getParent());
        assertOffersInBrowser(controller.get(), ORDER);
    }

    @Test
    public void anotherRaptLinkTakesTheOldWebViewScreenDown() {
        oldWebView();
        final ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, cardIntent(ORDER)).setup();
        final MainActivity activity = controller.get();
        final WebView webView = activity.getBridge().getWebView();

        // Neither a link the shell refuses nor the launcher icon changes anything.
        controller.newIntent(cardIntent("https://raptcards.com/account"));
        controller.newIntent(new Intent(Intent.ACTION_MAIN));
        assertNotNull(activity.findViewById(R.id.old_webview_screen));

        controller.newIntent(cardIntent(CARD));
        assertNull(activity.findViewById(R.id.old_webview_screen));
        assertEquals(View.VISIBLE, webView.getVisibility());
        assertEquals(activity.getBridge().getErrorUrl(), shadowOf(webView).getLastLoadedUrl());
        assertNull("the order is forgotten with its screen", activity.onRetainCustomNonConfigurationInstance());
    }

    @Test
    public void theOldWebViewScreenIsStillThereAfterTheScreenIsRebuilt() {
        oldWebView();
        final ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, cardIntent(ORDER)).setup();
        final MainActivity first = controller.get();

        controller.recreate();

        assertNotSame(first, controller.get());
        assertOffersInBrowser(controller.get(), ORDER);
    }

    /** A plain screen on which Android refuses every launch. */
    public static final class RefusedLaunches extends Activity {
        RuntimeException refusal;

        @Override
        public void startActivity(Intent intent) {
            throw refusal;
        }
    }

    @Test
    public void aRefusedBrowserLaunchTellsTheBuyerWhereToLook() {
        final RuntimeException[] refusals = {new ActivityNotFoundException(), new SecurityException()};
        for (RuntimeException refusal : refusals) {
            final RefusedLaunches activity = Robolectric.buildActivity(RefusedLaunches.class).setup().get();
            activity.refusal = refusal;
            final WebView webView = new WebView(activity);
            new OldWebViewScreen(activity, webView, new ShellActions(activity, webView)::openInBrowserOnly).show(ORDER);
            final TextView help = activity.findViewById(R.id.old_webview_no_browser);
            assertEquals(View.GONE, help.getVisibility());

            activity.findViewById(R.id.old_webview_open).performClick();

            assertEquals(refusal.toString(), View.VISIBLE, help.getVisibility());
            assertEquals(activity.getString(R.string.old_webview_no_browser), help.getText().toString());
        }
    }

    @Test
    public void aFailedCardIsReopenedByTryAgain() {
        final MainActivity activity = Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup().get();
        final WebView webView = activity.getBridge().getWebView();
        final RaptWebViewClient client = (RaptWebViewClient) webView.getWebViewClient();

        client.onPageStarted(webView, CARD, null);
        // A subresource failure changes nothing.
        client.onReceivedHttpError(webView, request("https://raptcards.com/x.png", false), new WebResourceResponse("text/plain", "utf-8", null));
        assertEquals("https://raptcards.com", shadowOf(webView).getLastLoadedUrl());

        client.onReceivedHttpError(webView, request(CARD, true), new WebResourceResponse("text/plain", "utf-8", null));
        final String errorPage = activity.getBridge().getErrorUrl();
        assertEquals(errorPage, shadowOf(webView).getLastLoadedUrl());
        assertTryAgainOpensTheCard(activity);
    }

    // Each of the next three leaves one callback as the only way the card could be remembered.

    @Test
    public void aPageStartAloneIsRemembered() {
        final MainActivity activity = launchedFromTheHomeScreen();
        final WebView webView = activity.getBridge().getWebView();
        webView.getWebViewClient().onPageStarted(webView, CARD, null);
        webView.loadUrl(activity.getBridge().getErrorUrl());
        assertTryAgainOpensTheCard(activity);
    }

    @Test
    public void aConnectionFailureBeforeAnyPageStartIsRemembered() {
        final MainActivity activity = launchedFromTheHomeScreen();
        final WebView webView = activity.getBridge().getWebView();
        webView.getWebViewClient().onReceivedError(webView, request(CARD, true), new LostConnection());
        assertTryAgainOpensTheCard(activity);
    }

    @Test
    public void anHttpErrorBeforeAnyPageStartIsRemembered() {
        final MainActivity activity = launchedFromTheHomeScreen();
        final WebView webView = activity.getBridge().getWebView();
        webView.getWebViewClient().onReceivedHttpError(webView, request(CARD, true), new WebResourceResponse("text/plain", "utf-8", null));
        assertTryAgainOpensTheCard(activity);
    }

    private static MainActivity launchedFromTheHomeScreen() {
        return Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup().get();
    }

    private static void assertTryAgainOpensTheCard(MainActivity activity) {
        final WebView webView = activity.getBridge().getWebView();
        final String errorPage = activity.getBridge().getErrorUrl();
        assertEquals("the error page must be showing", errorPage, shadowOf(webView).getLastLoadedUrl());
        webView.getWebViewClient().onPageStarted(webView, errorPage, null);

        assertTrue(webView.getWebViewClient().shouldOverrideUrlLoading(webView, request(RetryMemory.RETRY_LINK, true)));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(CARD, shadowOf(webView).getLastLoadedUrl());
    }

    @Test
    public void thePageCannotReadAppFilesThroughCapacitorsRoutes() throws IOException {
        final MainActivity activity = launchedFromTheHomeScreen();
        final String secret = "private bytes";
        final File file = new File(activity.getCacheDir(), "probe.txt");
        Files.write(file.toPath(), secret.getBytes(StandardCharsets.UTF_8));
        shadowOf(activity.getContentResolver()).registerInputStreamSupplier(
            Uri.parse("content://probe/secret"),
            () -> new ByteArrayInputStream(secret.getBytes(StandardCharsets.UTF_8))
        );
        final String fileUrl = SiteUrl.ORIGIN + "/_capacitor_file_" + file.getAbsolutePath();
        final String contentUrl = SiteUrl.ORIGIN + "/_capacitor_content_/probe/secret";

        // Capacitor itself would hand both over, so the refusals below are the shell's own.
        for (String url : new String[] { fileUrl, contentUrl }) {
            assertEquals(url, secret, body(activity.getBridge().getLocalServer().shouldInterceptRequest(request(url, false))));
        }

        final WebView webView = activity.getBridge().getWebView();
        final String httpUrl = SiteUrl.ORIGIN + "/_capacitor_http_interceptor_?u=https%3A%2F%2Fexample.com%2F";
        for (String url : new String[] { fileUrl, contentUrl, httpUrl }) {
            for (boolean mainFrame : new boolean[] { false, true }) {
                final WebResourceResponse response = webView.getWebViewClient().shouldInterceptRequest(webView, request(url, mainFrame));
                assertRefused(url, response);
            }
        }
    }

    /** The headers also tell the shell's own refusal from Capacitor's, which adds others. */
    private static void assertRefused(String url, WebResourceResponse response) throws IOException {
        assertNotNull(url, response);
        assertEquals(url, 403, response.getStatusCode());
        assertEquals(url, "", body(response));
        assertEquals(url, Collections.singletonMap("Cache-Control", "no-store"), response.getResponseHeaders());
    }

    @Test
    public void aFrameCannotLoadAPageFromAnotherSite() throws IOException {
        final MainActivity activity = launchedFromTheHomeScreen();
        final WebView webView = activity.getBridge().getWebView();
        for (String header : new String[] { "Upgrade-Insecure-Requests", "upgrade-insecure-requests" }) {
            final Map<String, String> page = Collections.singletonMap(header, "1");
            for (String url : new String[] {
                "https://example.com/pay",
                "https://checkout.example.com/c/pay/session",
                "https://shop.raptcards.com/",
                "http://raptcards.com/",
                activity.getBridge().getErrorUrl(),
            }) {
                assertRefused(url, webView.getWebViewClient().shouldInterceptRequest(webView, request(url, false, page)));
            }
            // The site's own page in a frame, and the main frame, are left to the WebView.
            assertNull(webView.getWebViewClient().shouldInterceptRequest(webView, request("https://raptcards.com/frame", false, page)));
            assertNull(webView.getWebViewClient().shouldInterceptRequest(webView, request("https://example.com/", true, page)));
        }
    }

    @Test
    public void imagesModelsAndScriptsFromOtherHostsStillLoad() {
        final WebView webView = launchedFromTheHomeScreen().getBridge().getWebView();
        final Map<String, String> headers = Collections.singletonMap("Accept", "*/*");
        for (String url : new String[] { "https://media.example.com/gift.glb", "https://media.example.com/a.jpg", "https://js.example.com/v1.js" }) {
            assertNull(url, webView.getWebViewClient().shouldInterceptRequest(webView, request(url, false, headers)));
            assertNull(url, webView.getWebViewClient().shouldInterceptRequest(webView, request(url, false, null)));
        }
        // An address with no path is not a Capacitor route.
        assertNull(webView.getWebViewClient().shouldInterceptRequest(webView, request("about:blank", false)));
    }

    @Test
    public void theBundledErrorPageStillLoads() throws IOException {
        final MainActivity activity = launchedFromTheHomeScreen();
        final WebView webView = activity.getBridge().getWebView();
        final WebResourceResponse response = webView
            .getWebViewClient()
            .shouldInterceptRequest(webView, request(activity.getBridge().getErrorUrl(), true));
        assertNotNull(response);
        assertEquals(200, response.getStatusCode());
        assertTrue(body(response).contains("Try again"));
    }

    private static String body(WebResourceResponse response) throws IOException {
        try (InputStream in = response.getData()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    public void framesCannotLaunchAnotherAppAndRefusalsAreSilent() {
        final MainActivity activity = Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup().get();
        final WebView webView = activity.getBridge().getWebView();
        final RaptWebViewClient client = (RaptWebViewClient) webView.getWebViewClient();

        assertTrue(client.shouldOverrideUrlLoading(webView, request(SceneViewerLinkTest.GOOD, false)));
        assertFalse(client.shouldOverrideUrlLoading(webView, request("https://raptcards.com/frame", false)));
        assertTrue(client.shouldOverrideUrlLoading(webView, request("https://example.com/", false)));
        assertTrue(client.shouldOverrideUrlLoading(webView, request("customscheme://open/SAMPLE_1", true)));
        assertNull(shadowOf(activity).getNextStartedActivity());
        for (ShadowLog.LogItem item : ShadowLog.getLogs()) {
            assertFalse(item.msg, String.valueOf(item.msg).contains("SAMPLE_1"));
        }

        assertTrue(client.shouldOverrideUrlLoading(webView, request("https://example.com/", true)));
        assertOnlyValidatedParts(shadowOf(activity).getNextStartedActivity(), "https://example.com/", null);
    }

    @Test
    public void aLinkWhileRunningOpensTheCardAndABadOneDoesNothing() {
        final ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup();
        final WebView webView = controller.get().getBridge().getWebView();
        controller.newIntent(cardIntent("https://raptcards.com/c/%2e%2e/account"));
        assertEquals("https://raptcards.com", shadowOf(webView).getLastLoadedUrl());
        controller.newIntent(cardIntent(CARD));
        assertEquals(CARD, shadowOf(webView).getLastLoadedUrl());
    }
}
