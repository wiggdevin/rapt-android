package com.zerosum.raptcards;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleCallback;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import androidx.webkit.ProxyConfig;
import androidx.webkit.ProxyController;
import androidx.webkit.WebViewFeature;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.json.JSONObject;
import org.junit.rules.ExternalResource;

/**
 * Drives the installed app on a device or emulator.
 *
 * <p>The WebView's traffic goes to a closed port, so WebView traffic never reaches the site in this
 * job: every page from the network fails the same way, while the bundled retry page still loads. A
 * test may move the proxy to its own server on the device. Only the WebView is cut off, not the rest
 * of the emulator. The app's own WebViewClient keeps doing the work: the recorder around it notes
 * what it was asked, and where a test serves a page or file, stands in for the network.
 *
 * <p>Only {@link #launch} and {@link #recreate} may build a screen. When Android rebuilds one on its
 * own, the test's page, recorder and counts go with the old screen, so the test fails and says so.
 */
final class DeviceShell extends ExternalResource {

    static final String HOME = "https://raptcards.com/";
    static final String CARD = "https://raptcards.com/c/SAMPLE_1";
    static final String OTHER_CARD = "https://raptcards.com/c/SAMPLE_2";
    static final String RETRY_TITLE = "Rapt cARds: page did not load";

    private static final long TIMEOUT_MS = 30_000;

    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();

    private volatile MainActivity activity;
    private volatile Recorder recorder;
    private volatile boolean resumed;

    /** Set by the calls that build a screen on purpose. */
    private volatile boolean screenAskedFor;
    /** Why the test can no longer trust what it sees: Android rebuilt the screen. */
    private volatile String rebuilt;
    /** What the current screen was built with. Main thread only. */
    private Configuration builtWith;

    private final ActivityLifecycleCallback watcher = (Activity changed, Stage stage) -> {
        if (!(changed instanceof MainActivity)) {
            return;
        }
        if (stage == Stage.CREATED) {
            // Straight after onCreate, in the same main thread message, so no WebView callback has
            // run yet and the recorder sees every one.
            final MainActivity created = (MainActivity) changed;
            final Configuration now = new Configuration(created.getResources().getConfiguration());
            if (!screenAskedFor) {
                rebuilt = "Android rebuilt the screen during the test (configuration changed since the old screen was built: 0x"
                    + Integer.toHexString(builtWith == null ? 0 : builtWith.diff(now)) + ")";
            }
            screenAskedFor = false;
            builtWith = now;
            final WebView webView = created.getBridge().getWebView();
            resumed = false;
            recorder = new Recorder(webView.getWebViewClient(), created.getBridge().getErrorUrl());
            webView.setWebViewClient(recorder);
            activity = created;
        } else if (stage == Stage.RESUMED && changed == activity) {
            resumed = true;
        }
    };

    static Intent launcher() {
        return new Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClass(InstrumentationRegistry.getInstrumentation().getTargetContext(), MainActivity.class);
    }

    /** A link as another app sends it: no package and no component, so Android picks the handler. */
    static Intent view(String url) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
    }

    /** The same link aimed at this app, for tests that are not about Android's routing. */
    static Intent viewInApp(String url) {
        return view(url).setClass(InstrumentationRegistry.getInstrumentation().getTargetContext(), MainActivity.class);
    }

    @Override
    protected void before() throws Throwable {
        cutTheNetwork();
        ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(watcher);
    }

    @Override
    protected void after() {
        final MainActivity open = activity;
        if (open != null) {
            instrumentation.runOnMainSync(open::finishAndRemoveTask);
            waitFor("the app to close", open::isDestroyed);
        }
        ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(watcher);
        // A test that waited for nothing after the rebuild must still fail.
        failIfRebuilt();
    }

    private static void cutTheNetwork() throws InterruptedException {
        assertTrue("this WebView cannot redirect its traffic", WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE));
        // Without this feature Capacitor fetches pages itself, around the WebView's proxy.
        assertTrue("this WebView is too old for the tests", WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT));
        proxyThrough(9);
    }

    /** Runs a command as the shell user, which may do what an app may not. Returns what it printed, or fails in time. */
    static String shellCommand(String command) throws IOException {
        final FutureTask<String> run = new FutureTask<>(() -> readShellCommand(command));
        final Thread reader = new Thread(run, "shell command");
        reader.setDaemon(true);
        reader.start();
        try {
            return run.get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException | ExecutionException e) {
            throw new IOException("The shell command did not finish: " + command, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted during the shell command: " + command, e);
        }
    }

    private static String readShellCommand(String command) throws IOException {
        final ParcelFileDescriptor output = InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command);
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(output)) {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            final byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** Sends the WebView's traffic to a port on the device: a closed one, or a test's own server. */
    static void proxyThrough(int port) throws InterruptedException {
        final CountDownLatch applied = new CountDownLatch(1);
        ProxyController.getInstance()
            .setProxyOverride(new ProxyConfig.Builder().addProxyRule("127.0.0.1:" + port).build(), Runnable::run, applied::countDown);
        assertTrue("the proxy override was not applied", applied.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
    }

    /** Touches the middle of the page as a finger does: a page lets only a person do some things. */
    void tapMiddle() {
        instrumentation.runOnMainSync(() -> {
            final WebView webView = webView();
            final long start = SystemClock.uptimeMillis();
            for (int action : new int[] { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP }) {
                final long time = action == MotionEvent.ACTION_DOWN ? start : start + 50;
                final MotionEvent event = MotionEvent.obtain(start, time, action, webView.getWidth() / 2f, webView.getHeight() / 2f, 0);
                event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                webView.dispatchTouchEvent(event);
                event.recycle();
            }
        });
    }

    /** Starts the app from nothing with this intent. */
    MainActivity launch(Intent intent) {
        activity = null;
        screenAskedFor = true;
        context.startActivity(new Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        await("the app to open", () -> activity != null && resumed);
        return activity;
    }

    /** Sends an intent the way another app would while this one is open. */
    void deliver(Intent intent) {
        context.startActivity(new Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /**
     * Hands the open screen a new intent.
     *
     * @return the address the WebView shows, or has just started to load, once it is handled
     */
    String handOver(Intent intent) {
        final MainActivity open = activity;
        return onMain(() -> {
            instrumentation.callActivityOnNewIntent(open, new Intent(intent));
            return open.getBridge().getWebView().getUrl();
        });
    }

    /** Destroys the screen, its bridge and its WebView, and builds new ones, as a font size change does. */
    MainActivity recreate() {
        final MainActivity old = activity;
        screenAskedFor = true;
        instrumentation.runOnMainSync(old::recreate);
        await("the screen to be recreated", () -> activity != old && resumed);
        return activity;
    }

    MainActivity activity() {
        return activity;
    }

    /** The recorder of the current screen. A recreated screen has a new one. */
    Recorder recorder() {
        return recorder;
    }

    <T> T onMain(Supplier<T> read) {
        final AtomicReference<T> value = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> value.set(read.get()));
        return value.get();
    }

    WebView webView() {
        return activity.getBridge().getWebView();
    }

    String title() {
        return onMain(() -> webView().getTitle());
    }

    void load(String url) {
        instrumentation.runOnMainSync(() -> webView().loadUrl(url));
    }

    /** Shows a page the WebView treats as the site's own, without a request to the site. */
    void openSitePage(String body) {
        final String page = "<!doctype html><title>SITE</title>" + body;
        instrumentation.runOnMainSync(() -> webView().loadDataWithBaseURL(HOME, page, "text/html", "utf-8", null));
        await(
            "a page on the site's origin",
            () -> "SITE".equals(title()) && "\"complete https://raptcards.com\"".equals(evaluate("document.readyState + ' ' + window.location.origin"))
        );
    }

    /** Runs script on the page that is showing and returns its result as JSON. */
    String evaluate(String script) {
        final AtomicReference<String> result = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> webView().evaluateJavascript(script, result::set));
        await("the script to finish", () -> result.get() != null);
        return result.get();
    }

    /**
     * Has the page try to go to an address, as a tapped link does.
     *
     * @return the app's answer: true when it kept the WebView from loading the address
     */
    boolean askFromPage(String url) {
        return ask("window", recorder.answers, url);
    }

    /** The same for the first frame on the page. */
    boolean askFromFrame(String url) {
        return ask("frames[0]", recorder.frameAnswers, url);
    }

    private boolean ask(String window, List<Boolean> answers, String url) {
        final int before = answers.size();
        evaluate(window + ".location.href = " + JSONObject.quote(url) + "; 0");
        await("the app to answer for " + url, () -> answers.size() > before);
        return answers.get(before);
    }

    void tapTryAgain() {
        evaluate("document.querySelector('a').click(); 0");
    }

    /** Waits until the bundled retry page has loaded this many times on the current screen. */
    void awaitRetryPage(int times) {
        await("retry page load " + times, () -> recorder.retryPages.get() >= times && RETRY_TITLE.equals(title()));
    }

    void awaitFailedLoads(String url, int times) {
        await(times + " failed load(s) of " + url, () -> recorder.failed.stream().filter(url::equals).count() >= times);
    }

    void await(String what, BooleanSupplier reached) {
        waitFor(what, () -> {
            failIfRebuilt();
            return reached.getAsBoolean();
        });
    }

    private void failIfRebuilt() {
        final String why = rebuilt;
        if (why != null) {
            throw new AssertionError(why);
        }
    }

    private void waitFor(String what, BooleanSupplier reached) {
        final long end = SystemClock.elapsedRealtime() + TIMEOUT_MS;
        while (!reached.getAsBoolean()) {
            if (SystemClock.elapsedRealtime() > end) {
                final Recorder current = recorder;
                throw new AssertionError("Timed out waiting for " + what + (current == null ? "" : ". Failed loads: " + current.failed));
            }
            SystemClock.sleep(50);
        }
    }

    /** Passes on to the app's client every callback it overrides, except the one only Android 6 calls. */
    static final class Recorder extends WebViewClient {

        /** Main frame addresses that failed to load, oldest first. */
        final List<String> failed = new CopyOnWriteArrayList<>();

        /** What the app answered each time the page asked to go somewhere. */
        final List<Boolean> answers = new CopyOnWriteArrayList<>();

        /** The same for the times a frame asked. */
        final List<Boolean> frameAnswers = new CopyOnWriteArrayList<>();

        /** Every request the WebView put to the app, oldest first. */
        final List<WebResourceRequest> requests = new CopyOnWriteArrayList<>();

        /** The addresses the app answered itself with an error status, and the status. */
        final Map<String, Integer> refused = new ConcurrentHashMap<>();

        /** Set while a test's own server, with a certificate nothing trusts, stands for the site. */
        volatile boolean trustTestServer;

        /** What the test serves in the network's place, by address. */
        private final Map<String, Served> served = new ConcurrentHashMap<>();

        final AtomicInteger retryPages = new AtomicInteger();

        private final WebViewClient app;
        private final String retryPageUrl;

        Recorder(WebViewClient app, String retryPageUrl) {
            assertTrue("the app's WebViewClient is not attached", app instanceof RaptWebViewClient);
            this.app = app;
            this.retryPageUrl = retryPageUrl;
        }

        /** Serves this at the address, for any page to read. */
        void serve(String url, String type, byte[] body) {
            served.put(url, new Served(type, body));
        }

        void serve(String url, String html) {
            serve(url, "text/html", html.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            final boolean answer = app.shouldOverrideUrlLoading(view, request);
            (request.isForMainFrame() ? answers : frameAnswers).add(answer);
            return answer;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            requests.add(request);
            // The app is asked first, so anything it refuses or answers itself stays that way.
            final WebResourceResponse own = app.shouldInterceptRequest(view, request);
            final String url = String.valueOf(request.getUrl());
            if (own != null) {
                if (own.getStatusCode() >= 400) {
                    refused.put(url, own.getStatusCode());
                }
                return own;
            }
            final Served file = served.get(url);
            if (file == null) {
                return null;
            }
            final Map<String, String> headers = new HashMap<>();
            headers.put("Access-Control-Allow-Origin", "*");
            headers.put("Cache-Control", "no-store");
            return new WebResourceResponse(file.type, "utf-8", 200, "OK", headers, new ByteArrayInputStream(file.body));
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            if (trustTestServer) {
                handler.proceed();
            } else {
                app.onReceivedSslError(view, handler, error);
            }
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            app.onPageStarted(view, url, favicon);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            app.onPageFinished(view, url);
            if (url.equals(retryPageUrl)) {
                retryPages.incrementAndGet();
            }
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            app.onReceivedError(view, request, error);
            if (request.isForMainFrame()) {
                failed.add(String.valueOf(request.getUrl()));
            }
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
            app.onReceivedHttpError(view, request, response);
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            return app.onRenderProcessGone(view, detail);
        }

        private static final class Served {

            final String type;
            final byte[] body;

            Served(String type, byte[] body) {
                this.type = type;
                this.body = body;
            }
        }
    }
}
