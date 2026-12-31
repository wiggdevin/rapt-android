package com.zerosum.raptcards;

import static com.zerosum.raptcards.DeviceShell.CARD;
import static com.zerosum.raptcards.DeviceShell.OTHER_CARD;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.res.Configuration;
import android.webkit.WebView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The bundled "did not load" page and its Try again link. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class RetryPageTest {

    /** Two cutout overlays every emulator image carries; the shell may switch them on. */
    private static final String CORNER = "com.android.internal.display.cutout.emulation.corner";
    private static final String DOUBLE = "com.android.internal.display.cutout.emulation.double";
    /** The line `cmd overlay list` prints for a cutout overlay that is on. */
    private static final Pattern CUTOUT_ON =
        Pattern.compile("^\\[x\\] (com\\.android\\.internal\\.display\\.cutout\\.emulation\\.\\S+)$", Pattern.MULTILINE);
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
        shell.openSitePage("");
        // Set after the load, so that loading the page again would not put it back.
        shell.evaluate("window.kept = 1");
        final AtomicReference<Configuration> last = new AtomicReference<>(shell.onMain(() -> new Configuration(screen.getResources().getConfiguration())));
        final AtomicInteger themes = new AtomicInteger();
        final AtomicInteger themesBefore = new AtomicInteger();
        // Told only when the screen takes the change itself. A rebuilt screen is never told.
        shell.onMain(() -> {
            screen.addOnConfigurationChangedListener(now -> {
                if ((last.getAndSet(new Configuration(now)).diff(now) & THEME_CHANGED) != 0) {
                    themes.incrementAndGet();
                }
            });
            return null;
        });

        // A developer's own device may have a cutout on already: use another, then put theirs back.
        final String theirs = cutoutThatIsOn();
        final String ours = CORNER.equals(theirs) ? DOUBLE : CORNER;
        try {
            // Inside, because the command may have worked even when reading its output fails.
            DeviceShell.shellCommand("cmd overlay enable-exclusive --category " + ours);
            shell.await("the screen to take the theme change", () -> themes.get() > 0);
            assertEquals(ours, cutoutThatIsOn());
            assertSame(screen, shell.activity());
            assertEquals("1", shell.evaluate("window.kept"));
        } finally {
            themesBefore.set(themes.get());
            DeviceShell.shellCommand(theirs == null ? "cmd overlay disable " + ours : "cmd overlay enable-exclusive --category " + theirs);
            assertEquals("the device's own cutout is back", theirs, cutoutThatIsOn());
        }
        // Seen out, so that it does not arrive during the next test.
        shell.await("the screen to take the theme change back", () -> themes.get() > themesBefore.get());
    }

    /** The cutout overlay that is on, or null. */
    private static String cutoutThatIsOn() throws IOException {
        final String overlays = DeviceShell.shellCommand("cmd overlay list android");
        // A listing that failed must not read as "none is on".
        assertTrue("no full list of overlays: " + overlays, overlays.contains(CORNER) && overlays.contains(DOUBLE));
        final Matcher on = CUTOUT_ON.matcher(overlays);
        return on.find() ? on.group(1) : null;
    }
}
