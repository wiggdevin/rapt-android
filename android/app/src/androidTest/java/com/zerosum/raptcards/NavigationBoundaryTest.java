package com.zerosum.raptcards;

import static androidx.test.espresso.intent.Intents.assertNoUnverifiedIntents;
import static androidx.test.espresso.intent.Intents.intended;
import static androidx.test.espresso.intent.Intents.intending;
import static androidx.test.espresso.intent.matcher.IntentMatchers.anyIntent;
import static com.zerosum.raptcards.DeviceShell.HOME;
import static com.zerosum.raptcards.DeviceShell.OTHER_CARD;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import androidx.test.espresso.intent.Intents;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import java.util.Arrays;
import java.util.Collections;
import java.util.Objects;
import org.hamcrest.Description;
import org.hamcrest.Matcher;
import org.hamcrest.TypeSafeMatcher;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** What stays in the WebView, what leaves the app and what goes nowhere, on a real WebView. */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 26)
public class NavigationBoundaryTest {

    private static final String MODEL = "file=https%3A%2F%2Fraptcards.com%2Fmodels%2Fgift.glb";
    private static final String ORDER_STATUS = "https://raptcards.com/order-status/";
    private static final String PAID = ORDER_STATUS + "?session_id=cs_test_SAMPLE1";

    @Rule
    public final DeviceShell shell = new DeviceShell();

    private boolean watchingIntents;

    @Before
    public void openTheAppAndHoldBackOtherApps() {
        shell.launch(DeviceShell.launcher());
        shell.awaitRetryPage(1);
        Intents.init();
        watchingIntents = true;
        // Every intent from here on is recorded and never really started.
        intending(anyIntent()).respondWith(new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null));
    }

    @After
    public void stopWatching() {
        if (watchingIntents) {
            Intents.release();
        }
    }

    @Test
    public void anotherHostOpensOutsideTheApp() {
        for (String url : new String[] { "https://example.com/pay", "https://shop.raptcards.com/", "https://raptcards.com.evil.example/c/SAMPLE_1" }) {
            assertTrue(url, shell.askFromPage(url));
            intended(bareView(url, null));
        }
        assertNoUnverifiedIntents();
        assertEquals("the WebView must not have tried them", Collections.singletonList(HOME), shell.recorder().failed);
    }

    @Test
    public void addressesTheShellDoesNotKnowGoNowhere() {
        for (String url : new String[] {
            "tel:+15555550100",
            "market://details?id=com.example",
            "customscheme://open/SAMPLE_1",
            "http://raptcards.com/c/SAMPLE_1",
            "intent://example.com/#Intent;scheme=https;package=com.example;end;",
        }) {
            assertTrue(url, shell.askFromPage(url));
        }
        assertNoUnverifiedIntents();
        assertEquals(Collections.singletonList(HOME), shell.recorder().failed);
    }

    @Test
    public void aCardLinkTappedOnAPageStaysInTheWebView() {
        assertFalse(shell.askFromPage(OTHER_CARD));
        shell.awaitFailedLoads(OTHER_CARD, 1);
        assertNoUnverifiedIntents();
    }

    @Test
    public void anOrderStatusLinkInThePageLoadsOnlyWhatTheRuleKeeps() {
        // Extra values removed.
        assertTrue(shell.askFromPage(PAID + "&next=x#top"));
        shell.awaitFailedLoads(PAID, 1);
        shell.awaitRetryPage(2);
        // Duplicate ids.
        assertTrue(shell.askFromPage(PAID + "&session_id=cs_live_SAMPLE2"));
        shell.awaitFailedLoads(ORDER_STATUS, 1);
        shell.awaitRetryPage(3);
        // An invalid id.
        assertTrue(shell.askFromPage(ORDER_STATUS + "?session_id=bad&next=x"));
        shell.awaitFailedLoads(ORDER_STATUS, 2);
        shell.awaitRetryPage(4);
        assertEquals(Arrays.asList(HOME, PAID, ORDER_STATUS, ORDER_STATUS), shell.recorder().failed);
        assertNoUnverifiedIntents();
    }

    @Test
    public void tryAgainOnAnOrderStatusPageKeepsOnlyTheSession() {
        assertTrue(shell.askFromPage(PAID + "&next=x"));
        shell.awaitFailedLoads(PAID, 1);
        shell.awaitRetryPage(2);

        shell.tapTryAgain();

        shell.awaitFailedLoads(PAID, 2);
        assertEquals(Arrays.asList(HOME, PAID, PAID), shell.recorder().failed);
    }

    @Test
    public void anImitationOfTheOrderStatusPageInThePageLoadsNothing() {
        for (String url : new String[] {
            "https://raptcards.com/order-status%2F?session_id=cs_test_SAMPLE1",
            "https://raptcards.com/order-status/extra?session_id=cs_test_SAMPLE1",
            "https://raptcards.com/order%2Dstatus/",
        }) {
            assertTrue(url, shell.askFromPage(url));
        }
        // The control: a page the app does allow loads, so the refusals above would have too.
        assertFalse(shell.askFromPage(OTHER_CARD));
        shell.awaitFailedLoads(OTHER_CARD, 1);
        assertEquals(Arrays.asList(HOME, OTHER_CARD), shell.recorder().failed);
        assertNoUnverifiedIntents();
    }

    @Test
    public void aCraftedCardLinkFromAnotherAppLoadsNothing() {
        final String retryPage = shell.onMain(() -> shell.webView().getUrl());
        for (String link : new String[] {
            "https://raptcards.com/c/%2e%2e/account",
            "https://raptcards.com/c/SAMPLE_1/../../account",
            "https://raptcards.com/c/SAMPLE_1/extra",
            "https://raptcards.com.evil.example/c/SAMPLE_1",
            "http://raptcards.com/c/SAMPLE_1",
        }) {
            // Read straight away: a later load would replace this one before it could fail.
            assertEquals(link, retryPage, shell.handOver(DeviceShell.view(link)));
        }
        // The control: a good link shows at once, so the checks above would have seen a load.
        assertEquals(OTHER_CARD, shell.handOver(DeviceShell.view(OTHER_CARD)));
        shell.awaitFailedLoads(OTHER_CARD, 1);
        assertEquals(Arrays.asList(HOME, OTHER_CARD), shell.recorder().failed);
        assertNoUnverifiedIntents();
    }

    @Test
    public void aSceneViewerLinkCannotCarryACardOutOfTheApp() {
        for (String query : new String[] {
            "file=https%3A%2F%2Fraptcards.com%2Fc%2FSAMPLE_1.glb",
            "file=https%3A%2F%2Fraptcards.com%2Fe%2FSAMPLE_1.glb",
            "file=https%3A%2F%2Fraptcards.com%2FC%2FSAMPLE_1.glb",
            MODEL + "&link=https%3A%2F%2Fraptcards.com%2Fc%2FSAMPLE_1",
            // No underscore: a title may not hold one anyway, which would hide the path rule.
            MODEL + "&title=raptcards.com%2Fc%2FABC123",
        }) {
            assertTrue(query, shell.askFromPage(sceneViewer(query)));
        }
        assertNoUnverifiedIntents();

        // The control: the same link with only a model does leave, so the refusals mean something.
        assertTrue(shell.askFromPage(sceneViewer(MODEL)));
        intended(bareView("https://arvr.google.com/scene-viewer/1.2?" + MODEL, "com.google.ar.core"));
        assertNoUnverifiedIntents();
    }

    /**
     * A frame navigating itself. {@link FrameRequestTest} covers a link a frame aims at the whole
     * page, and pages from other hosts inside a frame.
     */
    @Test
    public void aFrameCannotTakeItselfToAnotherAppOrTheViewer() {
        shell.openSitePage("<iframe></iframe>");
        for (String url : new String[] {
            "tel:+15555550100",
            "intent://example.com/#Intent;scheme=https;package=com.example;end;",
            sceneViewer(MODEL),
        }) {
            assertTrue(url, shell.askFromFrame(url));
        }
        assertNoUnverifiedIntents();

        // The control: the same viewer link from the page itself does leave.
        assertTrue(shell.askFromPage(sceneViewer(MODEL)));
        intended(bareView("https://arvr.google.com/scene-viewer/1.2?" + MODEL, "com.google.ar.core"));
        assertNoUnverifiedIntents();
    }

    /** The WebView asks the navigation hook about none of these loads. */
    @Test
    public void framesOfTheSiteAndBlankFramesStillLoad() {
        shell.recorder().serve(HOME + "frame", "<title>OWN</title>");
        shell.openSitePage("<iframe src='" + HOME + "frame'></iframe><iframe srcdoc='<title>DOC</title>'></iframe><iframe src='about:blank'></iframe>");
        assertEquals(
            "\"OWN DOC about:blank\"",
            shell.evaluate("[frames[0].document.title, frames[1].document.title, frames[2].location.href].join(' ')")
        );
        assertTrue(shell.recorder().frameAnswers.isEmpty());
    }

    private static String sceneViewer(String query) {
        return "intent://arvr.google.com/scene-viewer/1.2?" + query + "#Intent;scheme=https;package=com.google.ar.core;end;";
    }

    /** An outgoing VIEW the shell built: the address, the browsable category and at most a package. */
    private static Matcher<Intent> bareView(String url, String targetPackage) {
        return new TypeSafeMatcher<Intent>() {
            @Override
            protected boolean matchesSafely(Intent intent) {
                return Intent.ACTION_VIEW.equals(intent.getAction())
                    && url.equals(intent.getDataString())
                    && Objects.equals(targetPackage, intent.getPackage())
                    && Collections.singleton(Intent.CATEGORY_BROWSABLE).equals(intent.getCategories())
                    && intent.getComponent() == null
                    && intent.getSelector() == null
                    && intent.getType() == null
                    && intent.getExtras() == null;
            }

            @Override
            public void describeTo(Description description) {
                description.appendText("a bare VIEW of " + url + " for package " + targetPackage);
            }
        };
    }
}
