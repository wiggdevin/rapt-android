package com.zerosum.raptcards;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.webkit.LostConnection;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginHandle;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.PluginMethodHandle;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.fakes.RoboWebSettings;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.shadows.ShadowWebView;
import org.robolectric.util.ReflectionHelpers;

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

    @Test
    public void aPhoneWithNoBrowserIsToldWhereToLook() {
        final MainActivity activity = launchedFromTheHomeScreen();
        new OldWebViewScreen(activity, activity.getBridge().getWebView(), url -> false).show(ORDER_LOOKUP);
        final View screen = activity.findViewById(R.id.old_webview_screen);

        screen.findViewById(R.id.old_webview_open).performClick();

        assertEquals(View.VISIBLE, screen.findViewById(R.id.old_webview_no_browser).getVisibility());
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
    public void capacitorsBuiltInPluginsAreReplacedByEmptyOnes() {
        final Bridge bridge = launchedFromTheHomeScreen().getBridge();
        final Set<String> inherited = new TreeSet<>();
        for (Method method : Plugin.class.getMethods()) {
            if (method.isAnnotationPresent(PluginMethod.class)) {
                inherited.add(method.getName());
            }
        }

        assertEmpty(bridge.getPlugin("WebView"), EmptyPlugins.NoWebView.class, inherited);
        assertEmpty(bridge.getPlugin("CapacitorCookies"), EmptyPlugins.NoCookies.class, inherited);
        assertEmpty(bridge.getPlugin("CapacitorHttp"), EmptyPlugins.NoHttp.class, inherited);
    }

    private static void assertEmpty(PluginHandle handle, Class<? extends Plugin> stand, Set<String> inherited) {
        assertNotNull(stand.getSimpleName(), handle);
        assertEquals(stand, handle.getPluginClass());
        final Set<String> offered = new TreeSet<>();
        for (PluginMethodHandle method : handle.getMethods()) {
            offered.add(method.getName());
        }
        assertEquals(stand.getSimpleName(), inherited, offered);
    }

    @Test
    public void aSavedWebFolderIsForgottenBeforeCapacitorReadsIt() {
        // The first start records this build. Only a later start of the same build reads the folder.
        Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup().pause().stop().destroy();
        final Context context = RuntimeEnvironment.getApplication();
        final SharedPreferences saved = context.getSharedPreferences("CapWebViewSettings", Context.MODE_PRIVATE);
        final String folder = context.getFilesDir().getAbsolutePath();
        assertTrue(saved.edit().putString("serverBasePath", folder).commit());

        // The control: Capacitor on its own takes the folder.
        final BridgeActivity plain = Robolectric.buildActivity(BridgeActivity.class, new Intent(Intent.ACTION_MAIN)).setup().get();
        assertEquals(folder, plain.getBridge().getServerBasePath());

        final MainActivity activity = launchedFromTheHomeScreen();
        assertEquals("public", activity.getBridge().getServerBasePath());
        assertNull(saved.getString("serverBasePath", null));
    }

    @Test
    public void lockDownTurnsLocationOff() {
        final WebView webView = launchedFromTheHomeScreen().getBridge().getWebView();
        webView.getSettings().setGeolocationEnabled(true);

        RaptShellPlugin.lockDown(webView);

        assertFalse(((RoboWebSettings) webView.getSettings()).getGeolocationEnabled());
    }

    private static final String VIDEO = PermissionRequest.RESOURCE_VIDEO_CAPTURE;
    private static final String AUDIO = PermissionRequest.RESOURCE_AUDIO_CAPTURE;

    /** What a page asks the WebChromeClient for, and what it was told. */
    private static final class Asked extends PermissionRequest {

        private final String origin;
        private final String[] resources;
        String[] granted;
        boolean denied;
        int answers;

        Asked(String origin, String... resources) {
            this.origin = origin;
            this.resources = resources;
        }

        @Override
        public Uri getOrigin() {
            return Uri.parse(origin);
        }

        @Override
        public String[] getResources() {
            return resources;
        }

        @Override
        public void grant(String[] asked) {
            answers++;
            granted = asked;
        }

        @Override
        public void deny() {
            answers++;
            denied = true;
        }
    }

    private static Asked ask(WebChromeClient client, String origin, String... resources) {
        final Asked request = new Asked(origin, resources);
        client.onPermissionRequest(request);
        shadowOf(Looper.getMainLooper()).idle();
        return request;
    }

    @Test
    public void onlyTheSiteGetsTheCameraAndNothingElseIsGranted() {
        // The app holds every permission, so each refusal below is the shell's own.
        shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.MODIFY_AUDIO_SETTINGS);
        final WebChromeClient client = launchedFromTheHomeScreen().getBridge().getWebView().getWebChromeClient();

        // Android hands the origin over with a trailing slash.
        final Asked camera = ask(client, "https://raptcards.com/", VIDEO);
        assertArrayEquals(new String[] { VIDEO }, camera.granted);
        assertFalse(camera.denied);

        for (Asked refused : new Asked[] {
            ask(client, "https://example.com/", VIDEO),
            ask(client, "https://shop.raptcards.com/", VIDEO),
            ask(client, "https://raptcards.com/", AUDIO),
            ask(client, "https://raptcards.com/", VIDEO, AUDIO),
        }) {
            assertTrue(refused.origin, refused.denied);
            assertNull(refused.origin, refused.granted);
        }
    }

    /**
     * What Android does when its prompt closes: free the screen for another, then report the
     * result. No result at all is a prompt that Android cancelled.
     */
    private static void answerPrompt(Activity activity, int... result) {
        final ShadowActivity.PermissionsRequest prompt = shadowOf(activity).getLastRequestedPermission();
        assertArrayEquals(new String[] { Manifest.permission.CAMERA }, prompt.requestedPermissions);
        // Only the system's own reply path clears this, and calling the callback is not that path.
        ReflectionHelpers.setField(Activity.class, activity, "mHasCurrentPermissionsRequest", false);
        final String[] permissions = result.length == 0 ? new String[0] : prompt.requestedPermissions;
        activity.onRequestPermissionsResult(prompt.requestCode, permissions, result);
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void theCameraWaitsForTheAnswerGivenToAndroid() {
        final MainActivity activity = launchedFromTheHomeScreen();
        final WebChromeClient client = activity.getBridge().getWebView().getWebChromeClient();
        // A refusal, then a cancelled prompt, then consent. Capacitor alone takes the second for a yes.
        final int[][] results = { { PackageManager.PERMISSION_DENIED }, {}, { PackageManager.PERMISSION_GRANTED } };
        for (int[] result : results) {
            final Asked camera = ask(client, "https://raptcards.com/", VIDEO);
            assertEquals(0, camera.answers);

            // Asked again while the prompt is up: refused, and the first request still waits.
            final Asked meanwhile = ask(client, "https://raptcards.com/", VIDEO);
            assertTrue(meanwhile.denied);
            assertNull(meanwhile.granted);
            assertEquals(0, camera.answers);

            final boolean allowed = result.length == 1 && result[0] == PackageManager.PERMISSION_GRANTED;
            if (allowed) {
                // The reply below only carries the answer. This is the permission itself.
                shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.CAMERA);
            }
            answerPrompt(activity, result);

            assertEquals(1, camera.answers);
            assertEquals(!allowed, camera.denied);
            assertEquals(allowed, camera.granted != null);
            assertEquals(1, meanwhile.answers);
        }
    }

    /** A file input: what it accepts, and whether it asks to capture something new. */
    private static final class FileInput extends WebChromeClient.FileChooserParams {

        private final boolean capture;
        private final String type;

        FileInput(boolean capture, String type) {
            this.capture = capture;
            this.type = type;
        }

        @Override
        public int getMode() {
            return MODE_OPEN;
        }

        @Override
        public String[] getAcceptTypes() {
            return new String[] { type };
        }

        @Override
        public boolean isCaptureEnabled() {
            return capture;
        }

        @Override
        public CharSequence getTitle() {
            return null;
        }

        @Override
        public String getFilenameHint() {
            return null;
        }

        @Override
        public Intent createIntent() {
            return new Intent(Intent.ACTION_GET_CONTENT).setType(type);
        }
    }

    @Test
    public void theCameraAndACaptureInputNeverPromptTogether() {
        final MainActivity activity = launchedFromTheHomeScreen();
        final WebView webView = activity.getBridge().getWebView();
        final WebChromeClient client = webView.getWebChromeClient();
        final List<Uri[]> photos = new ArrayList<>();

        final FileInput photo = new FileInput(true, "image/*");

        // The input's prompt is up: the page's camera is refused and the input still waits.
        client.onShowFileChooser(webView, photos::add, photo);
        assertTrue(ask(client, "https://raptcards.com/", VIDEO).denied);
        assertEquals(0, photos.size());
        answerPrompt(activity, PackageManager.PERMISSION_DENIED);
        assertEquals(1, photos.size());

        // The page's prompt is up: the input gets nothing and the camera request still waits.
        final Asked camera = ask(client, "https://raptcards.com/", VIDEO);
        assertEquals(0, camera.answers);
        client.onShowFileChooser(webView, photos::add, photo);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, photos.size());
        assertNull(photos.get(1));
        // Inputs that need no permission open their picker as usual, so they are not answered yet.
        client.onShowFileChooser(webView, photos::add, new FileInput(false, "image/*"));
        client.onShowFileChooser(webView, photos::add, new FileInput(true, "audio/*"));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, photos.size());
        assertEquals(0, camera.answers);
        answerPrompt(activity, PackageManager.PERMISSION_DENIED);
        assertEquals(1, camera.answers);
    }

    @Test
    public void cameraRequestsMadeTogetherAreEachAnsweredOnce() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.CAMERA);
        final WebChromeClient client = launchedFromTheHomeScreen().getBridge().getWebView().getWebChromeClient();
        final Asked first = new Asked("https://raptcards.com/", VIDEO);
        final Asked second = new Asked("https://raptcards.com/", VIDEO);

        // Both arrive before the main thread runs anything either one queued.
        client.onPermissionRequest(first);
        client.onPermissionRequest(second);
        shadowOf(Looper.getMainLooper()).idle();

        for (Asked camera : new Asked[] { first, second }) {
            assertEquals(1, camera.answers);
            assertArrayEquals(new String[] { VIDEO }, camera.granted);
        }
    }

    @Test
    public void locationIsRefusedEvenWhenTheAppHoldsThePermission() {
        shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION);
        final WebChromeClient client = launchedFromTheHomeScreen().getBridge().getWebView().getWebChromeClient();
        final StringBuilder answers = new StringBuilder();

        client.onGeolocationPermissionsShowPrompt(
            "https://raptcards.com",
            (origin, allow, retain) -> answers.append(origin).append(' ').append(allow).append(' ').append(retain)
        );

        assertEquals("https://raptcards.com false false", answers.toString());
    }

    @Test
    public void aRebuiltScreenStartsOnThePageThatWasFailing() {
        final ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup();
        final MainActivity first = controller.get();
        final WebView webView = first.getBridge().getWebView();
        webView.getWebViewClient().onPageStarted(webView, CARD, null);
        webView.loadUrl(first.getBridge().getErrorUrl());

        controller.recreate();

        assertNotSame(first, controller.get());
        assertEquals(CARD, shadowOf(controller.get().getBridge().getWebView()).getLastLoadedUrl());
    }

    /** A screen whose bundled config cannot be read a second time. */
    public static class UnreadableConfigActivity extends MainActivity {

        @Override
        InputStream openConfig() throws IOException {
            throw new IOException("unreadable");
        }
    }

    @Test
    public void aLinkStillOpensWhenTheBundledConfigCannotBeRead() {
        final MainActivity activity = Robolectric.buildActivity(UnreadableConfigActivity.class, cardIntent(CARD)).setup().get();

        assertEquals(CARD, shadowOf(activity.getBridge().getWebView()).getLastLoadedUrl());
        assertNull("the raw link must be gone from the intent", activity.getIntent().getData());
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
