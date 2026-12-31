package com.zerosum.raptcards;

import static com.zerosum.raptcards.DeviceShell.CARD;
import static com.zerosum.raptcards.DeviceShell.OTHER_CARD;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;

import android.webkit.WebView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import java.util.Arrays;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The bundled "did not load" page and its Try again link. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class RetryPageTest {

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
}
