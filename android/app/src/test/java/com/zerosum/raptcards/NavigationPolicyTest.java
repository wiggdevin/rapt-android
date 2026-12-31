package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;

import com.zerosum.raptcards.NavigationPolicy.Decision;
import org.junit.Test;

public class NavigationPolicyTest {

    private static void decides(Decision expected, String... urls) {
        for (String url : urls) {
            assertEquals(String.valueOf(url), expected, NavigationPolicy.decide(url, true, ModelHosts.DEFAULT));
        }
    }

    @Test
    public void sitePagesStayInTheApp() {
        decides(Decision.IN_APP, "https://raptcards.com/", "https://raptcards.com", "https://raptcards.com/c/abc", "https://raptcards.com/shop?x=1#y", "https://raptcards.com:443/checkout");
    }

    @Test
    public void otherHttpsSitesGoToTheBrowser() {
        decides(
            Decision.BROWSER,
            "https://checkout.stripe.com/c/pay/cs_test_123",
            "https://www.raptcards.com/",
            "https://cdn.raptcards.com/x",
            "https://raptcards.com.evil.example/",
            "https://raptcards.com:8443/",
            "https://example.com/"
        );
    }

    @Test
    public void validSceneViewerLinksAreRecognised() {
        decides(Decision.SCENE_VIEWER, "intent://arvr.google.com/scene-viewer/1.2?file=https%3A%2F%2Fraptcards.com%2Fm.glb#Intent;scheme=https;package=com.google.ar.core;end;");
    }

    @Test
    public void everythingElseIsBlocked() {
        decides(
            Decision.BLOCK,
            "intent://evil.example/#Intent;scheme=https;end;",
            "intent://arvr.google.com/scene-viewer/1.2?file=https%3A%2F%2Fevil.example%2Fm.glb#Intent;scheme=https;package=com.google.ar.core;end;",
            "intent://arvr.google.com/scene-viewer/1.2?file=https%3A%2F%2Fraptcards.com%2Fm.glb#Intent;scheme=https;package=com.evil;end;",
            "intent:#Intent;component=com.evil/.Main;end",
            "http://raptcards.com/",
            "http://example.com/",
            "data:text/html,<script>alert(1)</script>",
            "data:text/html;base64,PHNjcmlwdD4=",
            "blob:https://raptcards.com/1234",
            "file:///data/data/com.zerosum.raptcards/x",
            "content://com.zerosum.raptcards.fileprovider/captures/x",
            "javascript:alert(1)",
            "about:blank",
            "market://details?id=com.evil",
            "raptcards://open",
            "com.zerosum.raptcards://x",
            "tel:+15555550100",
            "sms:+15555550100",
            "mailto:a@example.com",
            "https://user:pw@example.com/",
            "https://evil.example\\@raptcards.com/",
            "https://raptcards.com@evil.example/",
            "https://raptcards.com\\@evil.example/",
            "https://.raptcards.com/",
            "https:///nohost",
            "https://",
            "https://exa mple.com/",
            "https://example.com/a\\b",
            "https://example.com/\t",
            "https://example.com/\u007f",
            "https://example.com:/",
            "https://example.com:0/",
            "https://example.com:65536/",
            "https://example.com:99999/",
            "https://[fe80::1%25eth0]/",
            "https://example.com/\n",
            "https://ex\u0430mple.com/",
            "HTTPS://example.com/",
            "",
            null
        );
    }

    @Test
    public void lengthLimitIsExact() {
        final String base = "https://example.com/";
        decides(Decision.BROWSER, base + "a".repeat(4096 - base.length()));
        decides(Decision.BLOCK, base + "a".repeat(4097 - base.length()));
        decides(Decision.BROWSER, "https://example.com:65535/");
    }

    @Test
    public void embeddedFramesShowOnlyTheSiteAndNeverOpenAnotherApp() {
        for (String url : new String[] { "https://raptcards.com/", "https://raptcards.com:443/c/SAMPLE_1", "about:blank", "about:srcdoc" }) {
            assertEquals(url, Decision.IN_APP, NavigationPolicy.decide(url, false, ModelHosts.DEFAULT));
        }
        for (String url : new String[] {
            "https://example.com/pay",
            "https://checkout.example.com/c/pay/session",
            "https://www.raptcards.com/",
            "https://raptcards.com.evil.example/",
            "https://raptcards.com@evil.example/",
            "https://raptcards.com:8443/",
            "https://RAPTCARDS.COM/",
            "https://raptcards.com./",
            "https://xn--raptcards-90a.com/",
            "https://localhost/offline.html",
            "about:blank#x",
            "about:blank?x=1",
            "about:srcdoc#x",
            "about:srcdoc?x=1",
            "http://raptcards.com/",
            SceneViewerLinkTest.GOOD,
            "intent://evil.example/#Intent;scheme=https;end;",
            "http://example.com/",
            "data:text/html,x",
            "blob:https://raptcards.com/1",
            "javascript:alert(1)",
            "tel:+15555550100",
            "about:config",
            "https://example.com/a\\b",
            "",
            null,
        }) {
            assertEquals(String.valueOf(url), Decision.BLOCK, NavigationPolicy.decide(url, false, ModelHosts.DEFAULT));
        }
    }

    @Test
    public void aPaymentPageLeavesTheAppAndIsNeverFramed() {
        final String pay = "https://checkout.example.com/c/pay/session";
        assertEquals(Decision.BROWSER, NavigationPolicy.decide(pay, true, ModelHosts.DEFAULT));
        assertEquals(Decision.BLOCK, NavigationPolicy.decide(pay, false, ModelHosts.DEFAULT));
    }
}
