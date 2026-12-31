package com.zerosum.raptcards;

import static com.zerosum.raptcards.DeviceShell.CARD;
import static com.zerosum.raptcards.DeviceShell.OTHER_CARD;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

import android.content.res.Configuration;
import android.webkit.WebView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The bundled "did not load" page and its Try again link. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class RetryPageTest {

    /** An overlay every emulator image carries; the shell may switch it on. */
    private static final String OVERLAY = "com.android.internal.display.cutout.emulation.corner";
    /** ActivityInfo.CONFIG_ASSETS_PATHS: an overlay was laid over Android's resources. */
    private static final int THEME_CHANGED = 0x80000000;

    @Rule
    public final DeviceShell shell = new DeviceShell();

    @Test
    public void tryAgainReopensTheCardThatFailed() {
        shell.launch(DeviceShell.viewInApp(CARD));
        shell.awaitRetryPage(1);

        shell.tapTryAgain();

        shell.awaitFailedLoads(CARD, 2);
        shell.awaitRetryPage(2);
        assertEquals(Arrays.asList(CARD, CARD), shell.recorder().failed);
    }

    @Test
    public void theRetryPageStillWorksAfterTheBridgeIsRecreated() {
        shell.launch(DeviceShell.viewInApp(CARD));
        shell.awaitRetryPage(1);
        final WebView firstWebView = shell.onMain(shell::webView);

        shell.recreate();

        // A new bridge and WebView, with the app's client and the retry page in place again.
        assertNotSame(firstWebView, shell.onMain(shell::webView));
        shell.awaitRetryPage(1);
        assertFalse(shell.askFromPage(OTHER_CARD));
        shell.awaitFailedLoads(OTHER_CARD, 1);
        shell.awaitRetryPage(2);
        shell.tapTryAgain();
        shell.awaitFailedLoads(OTHER_CARD, 2);
        assertEquals(Arrays.asList(CARD, OTHER_CARD, OTHER_CARD), shell.recorder().failed);
    }

    /** Without this the new screen would start on the home page and Try again would lose the card. */
    @Test
    public void theCardThatFailedIsStillRememberedAfterRecreation() {
        shell.launch(DeviceShell.viewInApp(CARD));
        shell.awaitRetryPage(1);

        shell.recreate();
        shell.awaitRetryPage(1);
        shell.tapTryAgain();

        shell.awaitFailedLoads(CARD, 2);
        assertEquals(Arrays.asList(CARD, CARD), shell.recorder().failed);
    }

    /**
     * Android lays the wallpaper's colours over its own resources after boot, and again when the
     * wallpaper changes. It rebuilds any screen whose manifest entry does not say it can take that,
     * and the buyer loses the page they were on. A cutout overlay is the same kind of change.
     * Before Android 12 the system rebuilds every screen for this, whatever the manifest says.
     */
    @Test
    @SdkSuppress(minSdkVersion = 31)
    public void aThemeChangeByAndroidKeepsTheScreenAndItsPage() throws IOException {
        final MainActivity screen = shell.launch(DeviceShell.launcher());
        shell.awaitRetryPage(1);
        shell.openSitePage("<script>window.kept = 1</script>");
        final AtomicReference<Configuration> last = new AtomicReference<>(shell.onMain(() -> new Configuration(screen.getResources().getConfiguration())));
        final AtomicInteger themes = new AtomicInteger();
        // Told only when the screen takes the change itself. A rebuilt screen is never told.
        shell.onMain(() -> {
            screen.addOnConfigurationChangedListener(now -> {
                if ((last.getAndSet(new Configuration(now)).diff(now) & THEME_CHANGED) != 0) {
                    themes.incrementAndGet();
                }
            });
            return null;
        });

        DeviceShell.shellCommand("cmd overlay enable-exclusive --category " + OVERLAY);
        try {
            shell.await("the screen to take the theme change", () -> themes.get() > 0);
            assertSame(screen, shell.activity());
            assertEquals("1", shell.evaluate("window.kept"));
        } finally {
            DeviceShell.shellCommand("cmd overlay disable " + OVERLAY);
        }
        // Seen out, so that it does not arrive during the next test.
        shell.await("the screen to take the theme change back", () -> themes.get() > 1);
    }
}
