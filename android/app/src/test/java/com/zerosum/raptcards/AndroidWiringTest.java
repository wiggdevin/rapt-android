package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Looper;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ServiceWorkerWebSettings;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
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
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.shadows.ShadowWebView;

/** The Android half of the shell, run against Robolectric: real Intents, simulated WebView. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, shadows = AndroidWiringTest.NoServiceWorkers.class)
public class AndroidWiringTest {

    /** Robolectric has no service worker support, and Capacitor asks for it when it starts. */
    @Implements(ServiceWorkerController.class)
    public static class NoServiceWorkers {

        @Implementation
        protected static ServiceWorkerController getInstance() {
            return new ServiceWorkerController() {
                @Override
                public ServiceWorkerWebSettings getServiceWorkerWebSettings() {
                    return null;
                }

                @Override
                public void setServiceWorkerClient(ServiceWorkerClient client) {}
            };
        }
    }

    private static final String CARD = "https://raptcards.com/c/SAMPLE_1";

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
                return Collections.emptyMap();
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
    }

    @Test
    public void aCheckoutReturnWhileRunningWithoutASessionOpensTheLookup() {
        final ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup();
        final WebView webView = controller.get().getBridge().getWebView();
        controller.newIntent(cardIntent("https://raptcards.com/order-status/?session_id=nonsense&next=x"));
        assertEquals("https://raptcards.com/order-status/", shadowOf(webView).getLastLoadedUrl());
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
        client.onPageStarted(webView, errorPage, null);

        assertTrue(client.shouldOverrideUrlLoading(webView, request(RetryMemory.RETRY_LINK, true)));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(CARD, shadowOf(webView).getLastLoadedUrl());
    }

    @Test
    public void framesCannotLaunchAnotherAppAndRefusalsAreSilent() {
        final MainActivity activity = Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_MAIN)).setup().get();
        final WebView webView = activity.getBridge().getWebView();
        final RaptWebViewClient client = (RaptWebViewClient) webView.getWebViewClient();

        assertTrue(client.shouldOverrideUrlLoading(webView, request(SceneViewerLinkTest.GOOD, false)));
        assertFalse(client.shouldOverrideUrlLoading(webView, request("https://example.com/", false)));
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
