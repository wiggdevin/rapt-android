package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;

import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.webkit.WebSettings;
import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The WebView settings and objects the shell turns off, checked on a real WebView. */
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

    @Test
    public void aFileAddressDoesNotLoad() throws IOException {
        final File probe = writeProbe(context.getFilesDir());
        assertRefusedUnlessAllowed(Uri.fromFile(probe).toString(), settings -> settings.setAllowFileAccess(true));
    }

    @Test
    public void aContentAddressDoesNotLoad() throws IOException {
        // The one folder the app's own FileProvider shares.
        final File probe = writeProbe(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES));
        final Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", probe);
        assertRefusedUnlessAllowed(uri.toString(), settings -> settings.setAllowContentAccess(true));
    }

    @Test
    public void capacitorsCookieAndHttpObjectsAreNotOnThePage() {
        assertEquals("\"undefined undefined\"", shell.evaluate("typeof window.CapacitorCookiesAndroidInterface + ' ' + typeof window.CapacitorHttpAndroidInterface"));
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

    private static File writeProbe(File folder) throws IOException {
        final File probe = new File(folder, "probe.html");
        try (OutputStream out = new FileOutputStream(probe)) {
            out.write(("<!doctype html><title>" + PROBE_TITLE + "</title>").getBytes(StandardCharsets.UTF_8));
        }
        probe.deleteOnExit();
        return probe;
    }
}
