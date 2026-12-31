package com.zerosum.raptcards;

import static com.zerosum.raptcards.DeviceShell.CARD;
import static com.zerosum.raptcards.DeviceShell.HOME;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.ParcelFileDescriptor;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** App Links through Android's own routing, on a real package manager. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 31)
public class AppLinkTest {

    private static final String ENTITLEMENT = "https://raptcards.com/e/SAMPLE_1";

    /** Not decided yet: neither the path nor which query values survive. Do not guess them. */
    private static final String ORDER_STATUS_LINK = null;

    @Rule
    public final DeviceShell shell = new DeviceShell();

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test
    public void theInstalledManifestClaimsCardAndEntitlementLinksAndNothingElse() {
        for (String url : new String[] { CARD, ENTITLEMENT }) {
            assertEquals(url, Collections.singletonList(MainActivity.class.getName()), screensFor(url));
        }
        for (String url : new String[] {
            HOME,
            "https://raptcards.com/shop",
            "https://raptcards.com/help",
            "https://raptcards.com/c",
            "https://raptcards.com/cart",
            "https://raptcards.com/events",
            "https://www.raptcards.com/c/SAMPLE_1",
            "https://example.com/c/SAMPLE_1",
            "http://raptcards.com/c/SAMPLE_1",
            "raptcards://c/SAMPLE_1",
        }) {
            assertEquals(url, Collections.emptyList(), screensFor(url));
        }
    }

    @Test
    public void aCardLinkFromAnotherAppOpensTheCardInTheApp() throws IOException {
        assertOpensInTheApp(CARD + "?utm_source=qr#top", CARD);
        assertNull("the raw link must be gone from the intent", shell.activity().getIntent().getData());
    }

    @Test
    public void aLinkFollowedWhileTheAppIsOpenLoadsOnTheSameScreen() throws IOException {
        approveTheSite();
        final MainActivity first = shell.launch(DeviceShell.launcher());
        shell.awaitRetryPage(1);

        shell.deliver(DeviceShell.view(ENTITLEMENT));

        shell.awaitFailedLoads(ENTITLEMENT, 1);
        assertEquals(Arrays.asList(HOME, ENTITLEMENT), shell.recorder().failed);
        assertSame(first, shell.activity());
    }

    /**
     * Waiting on the Studio Lead for the order-status address. The app opens only /c/ and /e/
     * today. When it is decided: add the rule to the manifest, DeepLinkRouter and verify-apk.mjs,
     * set {@link #ORDER_STATUS_LINK} and remove the annotation.
     */
    @Ignore("Waiting on the Studio Lead: the order-status address is not decided")
    @Test
    public void anOrderStatusLinkOpensTheOrderInTheApp() throws IOException {
        assertNotNull("set ORDER_STATUS_LINK first", ORDER_STATUS_LINK);
        assertOpensInTheApp(ORDER_STATUS_LINK, ORDER_STATUS_LINK);
    }

    private void assertOpensInTheApp(String link, String loaded) throws IOException {
        approveTheSite();
        shell.launch(DeviceShell.view(link));
        shell.awaitRetryPage(1);
        assertEquals(Collections.singletonList(loaded), shell.recorder().failed);
    }

    /**
     * Stands in for domain verification, which needs the site's assetlinks.json. State 2 is
     * "approved", and Android applies it only to a domain an autoVerify filter declares.
     */
    private void approveTheSite() throws IOException {
        final String output = shellCommand("pm set-app-links --package " + context.getPackageName() + " 2 raptcards.com");
        final ResolveInfo handler = context.getPackageManager().resolveActivity(DeviceShell.view(CARD), PackageManager.MATCH_DEFAULT_ONLY);
        assertNotNull(output, handler);
        assertEquals(output + shellCommand("pm get-app-links " + context.getPackageName()), context.getPackageName(), handler.activityInfo.packageName);
    }

    /** The screens of this app that accept a link, asking only about this package. */
    @SuppressWarnings("deprecation")
    private List<String> screensFor(String url) {
        final Intent intent = DeviceShell.view(url).setPackage(context.getPackageName());
        final List<String> names = new ArrayList<>();
        for (ResolveInfo info : context.getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)) {
            names.add(info.activityInfo.name);
        }
        return names;
    }

    private static String shellCommand(String command) throws IOException {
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
}
