package com.zerosum.raptcards;

import static androidx.test.espresso.intent.Intents.intending;
import static androidx.test.espresso.intent.matcher.IntentMatchers.anyIntent;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.webkit.WebBackForwardList;
import android.webkit.WebView;
import androidx.test.espresso.intent.Intents;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import androidx.webkit.ProxyConfig;
import androidx.webkit.ProxyController;
import androidx.webkit.WebViewFeature;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The checkout return on a WebView that really is older than the minimum, as the Android 10 system
 * image ships it. CI runs this class alone on that image and passes {@code raptOldWebView=required},
 * so a newer WebView there fails the job instead of skipping the tests.
 */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26, maxSdkVersion = 29)
public class OldWebViewTest {

    private static final String LOOKUP = "https://raptcards.com/order-status/";
    private static final String ORDER = LOOKUP + "?session_id=cs_test_SAMPLE1";

    /** The first WebView the app shows the site on: android.minWebViewVersion in capacitor.config.ts. */
    private static final int MINIMUM_WEBVIEW = 83;

    private static final long TIMEOUT_MS = 30_000;

    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();

    private boolean watchingIntents;

    @Before
    public void onlyOnAnOldWebView() throws InterruptedException {
        final String version = WebView.getCurrentWebViewPackage().versionName;
        final boolean old = Integer.parseInt(version.split("\\.")[0]) < MINIMUM_WEBVIEW;
        if ("required".equals(InstrumentationRegistry.getArguments().getString("raptOldWebView"))) {
            assertTrue("this job needs a WebView below " + MINIMUM_WEBVIEW + ", found " + version, old);
        } else {
            assumeTrue(old);
        }
        // Nothing here should load from the site. The closed port stops the WebView's own requests,
        // where it can; without a document start script Capacitor fetches a page itself, around it.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            final CountDownLatch applied = new CountDownLatch(1);
            ProxyController.getInstance().setProxyOverride(new ProxyConfig.Builder().addProxyRule("127.0.0.1:9").build(), Runnable::run, applied::countDown);
            assertTrue("the proxy override was not applied", applied.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
        }
    }

    @After
    public void closeTheApp() {
        if (watchingIntents) {
            Intents.release();
        }
        final MainActivity open = resumed();
        if (open != null) {
            instrumentation.runOnMainSync(open::finishAndRemoveTask);
            await("the app to close", open::isDestroyed);
        }
    }

    @Test
    public void aCheckoutReturnShowsThePlainScreenAndSendsTheOrderToABrowser() {
        final MainActivity activity = launch(DeviceShell.viewInApp(ORDER + "&utm_source=mail#top"));

        assertTheScreenIsUp(activity);
        final Intent sent = tapOpen(activity);

        assertEquals(Intent.ACTION_VIEW, sent.getAction());
        assertEquals(ORDER, sent.getDataString());
        assertNull(sent.getExtras());

        // What Android itself would do with it: a browser can take it, and this app cannot.
        final List<String> handlers = packagesFor(sent);
        assertFalse("no browser on this image", handlers.isEmpty());
        assertFalse(handlers.toString(), handlers.contains(context.getPackageName()));
        // The control: without the selector the app would be offered its own link back.
        final Intent plain = new Intent(sent);
        plain.setSelector(null);
        assertTrue(packagesFor(plain).toString(), packagesFor(plain).contains(context.getPackageName()));
    }

    @Test
    public void theReturnToARunningAppShowsTheScreenAndACardLinkTakesItDown() {
        final MainActivity activity = launch(DeviceShell.launcher());
        assertNull(onMain(() -> activity.findViewById(R.id.old_webview_screen)));

        handOver(activity, DeviceShell.view(LOOKUP + "?session_id=not-a-session"));

        assertTheScreenIsUp(activity);
        assertEquals(LOOKUP, tapOpen(activity).getDataString());

        handOver(activity, DeviceShell.view(DeviceShell.CARD));

        assertNull(onMain(() -> activity.findViewById(R.id.old_webview_screen)));
        assertEquals(Integer.valueOf(View.VISIBLE), onMain(() -> activity.getBridge().getWebView().getVisibility()));
    }

    @Test
    public void theScreenAndItsOrderSurviveTheActivityBeingRecreated() {
        final MainActivity first = launch(DeviceShell.viewInApp(ORDER));
        assertTheScreenIsUp(first);

        instrumentation.runOnMainSync(first::recreate);
        await("the screen to be recreated", () -> resumed() != null && resumed() != first);
        final MainActivity second = resumed();

        assertNotSame(first, second);
        assertTheScreenIsUp(second);
        assertEquals(ORDER, tapOpen(second).getDataString());
    }

    /**
     * The screen and its button are on the display, over a hidden WebView that shows the bundled page
     * and has no order-status page in its history.
     */
    private void assertTheScreenIsUp(MainActivity activity) {
        await("the old WebView screen", () -> onMain(() -> {
            final View button = activity.findViewById(R.id.old_webview_open);
            return button != null && button.isShown() && button.getGlobalVisibleRect(new Rect());
        }));
        assertFalse(onMain(() -> activity.getBridge().isMinimumWebViewInstalled()));
        assertEquals(Integer.valueOf(View.INVISIBLE), onMain(() -> activity.getBridge().getWebView().getVisibility()));
        await("the bundled page", () -> onMain(() -> activity.getBridge().getErrorUrl().equals(activity.getBridge().getWebView().getUrl())));
        for (String url : history(activity)) {
            assertFalse("the WebView was sent the order", url.startsWith("https://raptcards.com/order-status"));
        }
    }

    /** Every page the WebView has been to, a failed load included. */
    private List<String> history(MainActivity activity) {
        return onMain(() -> {
            final WebBackForwardList pages = activity.getBridge().getWebView().copyBackForwardList();
            final List<String> urls = new ArrayList<>();
            for (int i = 0; i < pages.getSize(); i++) {
                urls.add(pages.getItemAtIndex(i).getUrl());
            }
            return urls;
        });
    }

    /** Taps the button with every launch held back, and returns what the app asked Android to open. */
    private Intent tapOpen(MainActivity activity) {
        if (!watchingIntents) {
            Intents.init();
            watchingIntents = true;
            intending(anyIntent()).respondWith(new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null));
        }
        final int before = Intents.getIntents().size();
        instrumentation.runOnMainSync(() -> activity.findViewById(R.id.old_webview_open).performClick());
        await("the browser to be asked for", () -> Intents.getIntents().size() > before);
        final Intent sent = Intents.getIntents().get(before);
        assertNotNull(sent.getSelector());
        return sent;
    }

    private List<String> packagesFor(Intent intent) {
        final List<String> names = new ArrayList<>();
        for (ResolveInfo info : context.getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)) {
            names.add(info.activityInfo.packageName);
        }
        return names;
    }

    private MainActivity launch(Intent intent) {
        context.startActivity(new Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await("the app to open", () -> resumed() != null);
        return resumed();
    }

    private void handOver(MainActivity activity, Intent intent) {
        instrumentation.runOnMainSync(() -> instrumentation.callActivityOnNewIntent(activity, new Intent(intent)));
    }

    /** The app's screen that is in front, or {@code null}. */
    private MainActivity resumed() {
        return onMain(() -> {
            for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                if (activity instanceof MainActivity) {
                    return (MainActivity) activity;
                }
            }
            return null;
        });
    }

    private <T> T onMain(Supplier<T> read) {
        final AtomicReference<T> value = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> value.set(read.get()));
        return value.get();
    }

    private void await(String what, BooleanSupplier reached) {
        final long end = SystemClock.elapsedRealtime() + TIMEOUT_MS;
        while (!reached.getAsBoolean()) {
            if (SystemClock.elapsedRealtime() > end) {
                throw new AssertionError("Timed out waiting for " + what);
            }
            SystemClock.sleep(50);
        }
    }
}
