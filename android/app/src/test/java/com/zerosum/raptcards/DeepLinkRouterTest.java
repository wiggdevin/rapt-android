package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class DeepLinkRouterTest {

    private static void accepted(String expected, String raw) {
        assertEquals(raw, expected, DeepLinkRouter.resolve(raw));
    }

    private static void rejected(String... raws) {
        for (String raw : raws) {
            assertNull(String.valueOf(raw), DeepLinkRouter.resolve(raw));
        }
    }

    @Test
    public void acceptsOneSegmentCardAndEntitlementLinks() {
        accepted("https://raptcards.com/c/abc123", "https://raptcards.com/c/abc123");
        accepted("https://raptcards.com/e/tok-9_Z", "https://raptcards.com/e/tok-9_Z");
        accepted("https://raptcards.com/c/a", "https://raptcards.com/c/a");
        accepted("https://raptcards.com/e/abc", "https://raptcards.com:443/e/abc");
        accepted("https://raptcards.com/c/" + "a".repeat(128), "https://raptcards.com/c/" + "a".repeat(128));
    }

    private static final String ORDER_STATUS = "https://raptcards.com/order-status/";
    private static final String WITH_SESSION = ORDER_STATUS + "?session_id=cs_test_a1B2";

    @Test
    public void keepsAWellFormedCheckoutSessionOnTheOrderStatusPage() {
        for (String link : new String[] {
            WITH_SESSION,
            "https://raptcards.com/order-status?session_id=cs_test_a1B2",
            "https://raptcards.com:443/order-status/?session_id=cs_test_a1B2",
        }) {
            accepted(WITH_SESSION, link);
        }
        accepted(ORDER_STATUS + "?session_id=cs_live_Z9", ORDER_STATUS + "?session_id=cs_live_Z9");
        // The shortest ids the rule allows.
        accepted(ORDER_STATUS + "?session_id=cs_test_A", ORDER_STATUS + "?session_id=cs_test_A");
        accepted(ORDER_STATUS + "?session_id=cs_live_0", ORDER_STATUS + "?session_id=cs_live_0");
        // The longest id Stripe issues.
        final String longId = "cs_live_" + "a".repeat(247);
        accepted(ORDER_STATUS + "?session_id=" + longId, ORDER_STATUS + "?session_id=" + longId);
    }

    @Test
    public void dropsEveryOtherQueryValueAndTheFragmentFromOrderStatus() {
        for (String rest : new String[] {
            "?utm_source=email&session_id=cs_test_a1B2&next=https://evil.example/",
            "?&&session_id=cs_test_a1B2&",
            "?session_id=cs_test_a1B2#top",
            "?session_id=cs_test_a1B2#session_id=cs_live_other",
            "?session_id=cs_test_a1B2&redirect=%2F%2Fevil.example&session%5Fid=cs_live_other",
            // Junk next to the session is dropped with everything else.
            "?note=a b&session_id=cs_test_a1B2",
            "?name=caf\u00e9&session_id=cs_test_a1B2",
            "?path=\\\\evil.example&session_id=cs_test_a1B2",
            "?session_id=cs_test_a1B2#\u202e\r\n",
            "?session_ids=x&session_id=cs_test_a1B2",
            // However long the rest is.
            "?session_id=cs_test_a1B2&pad=" + "a".repeat(5000),
            "?pad=" + "a".repeat(5000) + "&session_id=cs_test_a1B2",
            "?session_id=cs_test_a1B2#" + "a".repeat(5000),
        }) {
            accepted(WITH_SESSION, ORDER_STATUS + rest);
        }
    }

    @Test
    public void opensTheOrderLookupWhenThereIsNoUsableSession() {
        accepted(ORDER_STATUS, "https://raptcards.com/order-status");
        accepted(ORDER_STATUS, "https://raptcards.com:443/order-status");
        for (String rest : new String[] {
            "",
            "?",
            "?utm_source=email",
            "#session_id=cs_test_a1B2",
            "?x=1#&session_id=cs_test_a1B2",
            "?session_id",
            "?session_id=",
            "?session_id=cs_test_",
            "?session_id=cs_prod_a1B2",
            "?session_id=CS_TEST_a1B2",
            "?session_id=pi_a1B2",
            "?session_id=cs_test_a1_B2",
            "?session_id=cs_test_a1-B2",
            "?session_id=cs_test_a1+B2",
            "?session_id=cs_test_a1B2=",
            "?session_id=cs_test_a1B2;x=1",
            "?session_id=cs_test_a1B2/../account",
            "?session_id=https://evil.example/",
            // The placeholder, if checkout ever fails to fill it in.
            "?session_id={CHECKOUT_SESSION_ID}",
            // Nothing is decoded, in the value or in the name.
            "?session_id=cs_test_a1B2%20",
            "?session_id=cs%5Ftest%5Fa1B2",
            "?session_id=%63s_test_a1B2",
            "?session%5Fid=cs_test_a1B2",
            "?Session_Id=cs_test_a1B2",
            "??session_id=cs_test_a1B2",
            "?next=?session_id=cs_test_a1B2",
            "?session_id= cs_test_a1B2",
            "?session_id=cs_test_a1B2 ",
            "?session_id=cs_test_a1B2\n",
            "?session_id=cs_test_a1B2\u0000",
            "?session_id=cs_test_a1\u0412",
            // Named twice: neither is chosen.
            "?session_id=cs_test_a1B2&session_id=cs_test_a1B2",
            "?session_id=cs_test_a1B2&session_id=cs_live_other",
            "?session_id=junk&session_id=cs_test_a1B2",
            "?session_id=cs_test_a1B2&session_id",
            "?session_id=&session_id=cs_test_a1B2",
            "?session_id&session_id=cs_test_a1B2",
            // Only the exact name counts.
            "?session_idx=cs_test_a1B2",
            "?session_id[]=cs_test_a1B2",
            // Longer than any id Stripe issues.
            "?session_id=cs_live_" + "a".repeat(248),
        }) {
            accepted(ORDER_STATUS, ORDER_STATUS + rest);
        }
    }

    @Test
    public void refusesLookalikeOrderStatusAddresses() {
        final String query = "?session_id=cs_test_a1B2";
        for (String address : new String[] {
            "https://raptcards.com/order-status//",
            "https://raptcards.com//order-status/",
            "https://raptcards.com/order-status/extra",
            "https://raptcards.com/order-status/..",
            "https://raptcards.com/order-status/../account",
            "https://raptcards.com/order-status.html",
            "https://raptcards.com/order-statuses",
            "https://raptcards.com/order-status-x",
            "https://raptcards.com/order-status;x=1",
            "https://raptcards.com/order",
            "https://raptcards.com/orders/",
            "https://raptcards.com/account/order-status/",
            "https://raptcards.com/thanks",
            "https://raptcards.com/cart/",
            "https://raptcards.com/Order-Status/",
            "https://raptcards.com/order%2Dstatus/",
            "https://raptcards.com/%6Frder-status/",
            "https://raptcards.com/order-status%2F",
            "https://raptcards.com/order-status%3F",
            "https://raptcards.com/order-status%23",
            "https://raptcards.com/x/%2e%2e/order-status/",
            "https://raptcards.com/order-status\\",
            "https://raptcards.com/order-status /",
            "https://raptcards.com/order-status\n",
            "https://raptcards.com/order\u2010status/",
            "https://www.raptcards.com/order-status/",
            "https://shop.raptcards.com/order-status/",
            "https://example.com/order-status/",
            "https://raptcards.com.evil.example/order-status/",
            "https://evilraptcards.com/order-status/",
            "https://raptcardsxcom/order-status/",
            "https://raptcards.com./order-status/",
            "https://raptcards.com:8443/order-status/",
            "https://raptcards.com:/order-status/",
            "https://raptcards.com@evil.example/order-status/",
            "https://evil.example@raptcards.com/order-status/",
            "https://evil.example\\@raptcards.com/order-status/",
            "https://RaptCards.com/order-status/",
            "HTTPS://raptcards.com/order-status/",
            "http://raptcards.com/order-status/",
            "raptcards://order-status/",
            "intent://raptcards.com/order-status/",
            " https://raptcards.com/order-status/",
        }) {
            rejected(address, address + query);
        }
        rejected("https://example.com/?u=https://raptcards.com/order-status/");
    }

    @Test
    public void recognisesAddressesThatImitateTheOrderStatusPage() {
        for (String url : new String[] {
            "https://raptcards.com/order-status%2F",
            "https://raptcards.com/order-status%2F?session_id=cs_test_A",
            "https://raptcards.com/order%2Dstatus/",
            "https://raptcards.com/%6Frder-status/",
            "https://raptcards.com/order-status%252F",
            "https://raptcards.com/order-status%3Fsession_id=cs_test_A",
            "https://raptcards.com/order-status%23",
            "https://raptcards.com/order-status%20",
            "https://raptcards.com/order-status%00",
            "https://raptcards.com/order-status/extra",
            "https://raptcards.com/order-status/index.html",
            "https://raptcards.com/order-status//",
            "https://raptcards.com//order-status/",
            "https://raptcards.com/order-status.html",
            "https://raptcards.com/order-status;x=1",
            "https://raptcards.com/Order-Status/",
            "https://raptcards.com:443/order-status/extra",
            "https://raptcards.com/x/../order-status/",
            "https://raptcards.com/x%2F..%2Forder-status",
            "https://raptcards.com/order-status%2F..%2Faccount",
            "https://raptcards.com/./order-status/extra",
        }) {
            assertTrue(url, DeepLinkRouter.imitatesOrderStatus(url));
            assertNull(url, DeepLinkRouter.orderStatus(url));
            rejected(url);
        }
        for (String url : new String[] {
            "https://raptcards.com",
            "https://raptcards.com/",
            "https://raptcards.com/shop",
            "https://raptcards.com/c/abc",
            "https://raptcards.com/order",
            "https://raptcards.com/orders/",
            "https://raptcards.com/order-statuses",
            "https://raptcards.com/order-status-help",
            "https://raptcards.com/help/order-status",
            "https://raptcards.com/shop?next=/order-status/extra",
            "https://raptcards.com/shop#/order-status/extra",
            // The accepted spellings are not imitations, whatever follows them.
            ORDER_STATUS,
            ORDER_STATUS + "?session_id=junk#x",
            "https://raptcards.com/order-status",
            // Other sites are not the app's to judge.
            "https://example.com/order-status/extra",
            "http://raptcards.com/order-status/extra",
            "",
            null,
        }) {
            assertFalse(String.valueOf(url), DeepLinkRouter.imitatesOrderStatus(url));
        }
    }

    @Test
    public void dropsQueryAndFragment() {
        accepted("https://raptcards.com/c/abc", "https://raptcards.com/c/abc?src=nfc&v=2#play");
        accepted("https://raptcards.com/c/abc", "https://raptcards.com/c/abc#play");
        accepted("https://raptcards.com/c/abc", "https://raptcards.com/c/abc?");
        accepted("https://raptcards.com/c/abc", "https://raptcards.com/c/abc?next=https://evil.example/");
    }

    @Test
    public void keepsOnlyAllowListedQueryKeysWithPlainValues() {
        final Set<String> allowed = new HashSet<>(Arrays.asList("src", "v"));
        assertEquals("https://raptcards.com/c/abc?src=nfc&v=2", DeepLinkRouter.resolve("https://raptcards.com/c/abc?src=nfc&x=1&v=2#f", allowed));
        assertEquals("https://raptcards.com/c/abc", DeepLinkRouter.resolve("https://raptcards.com/c/abc?src=a%2Fb&next=1", allowed));
        assertEquals("https://raptcards.com/c/abc?src=", DeepLinkRouter.resolve("https://raptcards.com/c/abc?src", allowed));
        assertEquals(0, DeepLinkRouter.ALLOWED_QUERY_KEYS.size());
    }

    @Test
    public void rejectsEncodedAndPlainDotSegments() {
        rejected(
            "https://raptcards.com/c/%2e%2e/account",
            "https://raptcards.com/c/%2E%2E/account",
            "https://raptcards.com/c/.%2e/account",
            "https://raptcards.com/c/%2e./account",
            "https://raptcards.com/c/%2e/account",
            "https://raptcards.com/c/%2e%2e",
            "https://raptcards.com/c/../admin",
            "https://raptcards.com/c/./x/../../admin",
            "https://raptcards.com/c/..",
            "https://raptcards.com/c/.",
            "https://raptcards.com/c/a.b",
            "https://raptcards.com/c/%61bc"
        );
    }

    @Test
    public void rejectsOtherPathShapes() {
        rejected(
            "https://raptcards.com/",
            "https://raptcards.com",
            "https://raptcards.com/c",
            "https://raptcards.com/c/",
            "https://raptcards.com/e/",
            "https://raptcards.com/c/abc/",
            "https://raptcards.com/c/abc/deeper",
            "https://raptcards.com/c//abc",
            "https://raptcards.com//c/abc",
            "https://raptcards.com/checkout/abc",
            "https://raptcards.com/C/abc",
            "https://raptcards.com/admin/c/abc",
            "https://raptcards.com/c/abc;x=1",
            "https://raptcards.com/c/" + "a".repeat(129)
        );
    }

    @Test
    public void rejectsOtherAuthorities() {
        rejected(
            "https://raptcards.com:/c/abc",
            "https://raptcards.com:0443/c/abc",
            "https://raptcards.com:8443/c/abc",
            "https://raptcards.com:80/c/abc",
            "https://raptcards.com./c/abc",
            "https://.raptcards.com/c/abc",
            "https://www.raptcards.com/c/abc",
            "https://evil.example/c/abc",
            "https://raptcards.com.evil.example/c/abc",
            "https://evilraptcards.com/c/abc",
            "https://raptcards.com@evil.example/c/abc",
            "https://evil.example@raptcards.com/c/abc",
            "https://user:pw@raptcards.com/c/abc",
            "https://evil.example\\@raptcards.com/c/abc",
            "https://raptcards.com\\@evil.example/c/abc",
            "https://RaptCards.com/c/abc",
            "HTTPS://raptcards.com/c/abc"
        );
    }

    @Test
    public void rejectsOtherSchemes() {
        rejected(
            "http://raptcards.com/c/abc",
            "javascript:alert(1)",
            "intent://raptcards.com/c/abc#Intent;scheme=https;end",
            "file:///c/abc",
            "data:text/html,https://raptcards.com/c/abc",
            "//raptcards.com/c/abc",
            "raptcards.com/c/abc"
        );
    }

    @Test
    public void rejectsControlBytesNonAsciiAndMalformedInput() {
        rejected(
            "https://raptcards.com/c/abc%00",
            "https://raptcards.com/c/abc%0d%0aSet-Cookie:x",
            "https://raptcards.com/c/abc\u0000",
            "https://raptcards.com/c/abc\r\n",
            "https://raptcards.com/c/abc\n",
            "https://raptcards.com/c/a b",
            " https://raptcards.com/c/abc",
            "https://raptcards.com/c/abc ",
            "https://raptcards.com/c/caf\u00e9",
            "https://raptcards.com/c/abc\u202e",
            "https://raptcards.com/c/\u0430bc",
            "https://r\u0430ptcards.com/c/abc",
            "https://raptcards.com/c/abc?x=\u202e",
            "",
            null,
            "https://raptcards.com/c/abc?" + "a".repeat(2100)
        );
    }
}
