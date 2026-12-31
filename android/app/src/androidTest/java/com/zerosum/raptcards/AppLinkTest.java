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
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** App Links through Android's own routing, on a real package manager. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 31)
public class AppLinkTest {

    private static final String ENTITLEMENT = "https://raptcards.com/e/SAMPLE_1";

    private static final String ORDER_STATUS = "https://raptcards.com/order-status/";
    /** Where checkout sends the buyer back. */
    private static final String ORDER_STATUS_LINK = ORDER_STATUS + "?session_id=cs_test_SAMPLE1";

    @Rule
    public final DeviceShell shell = new DeviceShell();

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test
    public void theInstalledManifestClaimsCardEntitlementAndOrderStatusLinksAndNothingElse() {
        for (String url : new String[] { CARD, ENTITLEMENT, ORDER_STATUS_LINK, ORDER_STATUS, "https://raptcards.com/order-status" }) {
            assertEquals(url, Collections.singletonList(MainActivity.class.getName()), screensFor(url));
        }
        for (String url : new String[] {
            HOME,
            "https://raptcards.com/shop",
            "https://raptcards.com/help",
            "https://raptcards.com/c",
            "https://raptcards.com/cart",
            "https://raptcards.com/events",
            "https://raptcards.com/order-status/extra",
            "https://raptcards.com/order-status-x",
            "https://raptcards.com/order-statuses",
            "https://raptcards.com/orders",
            "https://raptcards.com/cart/",
            "https://www.raptcards.com/order-status/",
            "https://example.com/order-status/",
            "http://raptcards.com/order-status/",
            "raptcards://order-status/",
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

    @Test
    public void anOrderStatusLinkOpensTheOrderInTheApp() throws IOException {
        assertOpensInTheApp(ORDER_STATUS_LINK + "&utm_source=mail#top", ORDER_STATUS_LINK);
        assertNull("the raw link must be gone from the intent", shell.activity().getIntent().getData());
    }

    @Test
    public void anOrderStatusLinkWithoutAUsableSessionOpensTheLookup() throws IOException {
        assertOpensInTheApp("https://raptcards.com/order-status?session_id=not-a-session&next=x", ORDER_STATUS);
    }

    /** The buyer paid in the browser and comes back while the app is still open. */
    @Test
    public void theCheckoutReturnLoadsOnTheScreenTheBuyerLeft() throws IOException {
        approveTheSite();
        final MainActivity first = shell.launch(DeviceShell.launcher());
        shell.awaitRetryPage(1);

        shell.deliver(DeviceShell.view(ORDER_STATUS_LINK));

        shell.awaitFailedLoads(ORDER_STATUS_LINK, 1);
        assertEquals(Arrays.asList(HOME, ORDER_STATUS_LINK), shell.recorder().failed);
        assertSame(first, shell.activity());
    }

    /** Handed straight to the screen, as an app naming it could, past the manifest filter. */
    @Test
    public void aLookalikeOrderStatusLinkLoadsNothing() {
        shell.launch(DeviceShell.launcher());
        shell.awaitRetryPage(1);
        final String retryPage = shell.onMain(() -> shell.webView().getUrl());
        for (String link : new String[] {
            "https://raptcards.com/order%2Dstatus/?session_id=cs_test_SAMPLE1",
            "https://raptcards.com/order-status%2F?session_id=cs_test_SAMPLE1",
            "https://raptcards.com/order-status/extra?session_id=cs_test_SAMPLE1",
            "https://raptcards.com/order-status/../account?session_id=cs_test_SAMPLE1",
            "https://raptcards.com.evil.example/order-status/?session_id=cs_test_SAMPLE1",
            "http://raptcards.com/order-status/?session_id=cs_test_SAMPLE1",
        }) {
            // Read straight away: a later load would replace this one before it could fail.
            assertEquals(link, retryPage, shell.handOver(DeviceShell.view(link)));
        }
        // The control: a real one shows at once, here without the session it cannot use.
        assertEquals(ORDER_STATUS, shell.handOver(DeviceShell.view(ORDER_STATUS + "?session_id=bad")));
        shell.awaitFailedLoads(ORDER_STATUS, 1);
        assertEquals(Arrays.asList(HOME, ORDER_STATUS), shell.recorder().failed);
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
