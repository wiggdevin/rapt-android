package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.Set;
import org.junit.Test;

public class SceneViewerLinkTest {

    private static final String FILE = "file=https%3A%2F%2Fraptcards.com%2Fmodels%2Fgift.glb";
    private static final String HEAD = "intent://arvr.google.com/scene-viewer/1.2?mode=ar_only&" + FILE;
    private static final String GOOGLE_APP = "package=com.google.android.googlequicksearchbox";
    private static final String ARCORE = "package=com.google.ar.core";
    private static final String VIEW = "action=android.intent.action.VIEW";
    static final String GOOD = HEAD + "#Intent;scheme=https;" + ARCORE + ";" + VIEW + ";end;";

    private static SceneViewerLink parse(String raw) {
        return SceneViewerLink.parse(raw, ModelHosts.DEFAULT);
    }

    private static void rejected(String... raws) {
        for (String raw : raws) {
            assertNull(String.valueOf(raw), parse(raw));
        }
    }

    @Test
    public void parsesTheLinkTheWebPlayerEmits() {
        final SceneViewerLink link = parse(GOOD);
        assertNotNull(link);
        assertEquals("https://arvr.google.com/scene-viewer/1.2?mode=ar_only&" + FILE, link.dataUrl);
        assertEquals("com.google.ar.core", link.targetPackage);
        assertNull(link.fallbackUrl);
    }

    @Test
    public void acceptsBothGooglePackagesAndVersionForms() {
        assertEquals("com.google.android.googlequicksearchbox", parse(HEAD + "#Intent;scheme=https;" + GOOGLE_APP + ";end;").targetPackage);
        assertNotNull(parse(HEAD + "#Intent;scheme=https;" + ARCORE + ";end"));
        assertNotNull(parse(HEAD.replace("/1.2", "/1.0") + "#Intent;scheme=https;" + ARCORE + ";end;"));
        assertNotNull(parse(HEAD.replace("/1.2", "") + "#Intent;scheme=https;" + ARCORE + ";end;"));
        assertNotNull(parse(HEAD + "#Intent;scheme=https;" + ARCORE + ";category=android.intent.category.BROWSABLE;end;"));
    }

    @Test
    public void keepsOnlyAFallbackOnTheRaptSite() {
        final String base = HEAD + "#Intent;scheme=https;" + ARCORE + ";S.browser_fallback_url=";
        assertEquals("https://raptcards.com/c/abc", parse(base + "https%3A%2F%2Fraptcards.com%2Fc%2Fabc;end;").fallbackUrl);
        for (String fallback : new String[] {
            "https%3A%2F%2Fevil.example%2F",
            "https%3A%2F%2Fcdn.raptcards.com%2F",
            "https%3A%2F%2F.raptcards.com%2F",
            "https%3A%2F%2Fevil.example%5C%40raptcards.com%2F",
            "https%3A%2F%2Fevil.example%40raptcards.com%2F",
            "http%3A%2F%2Fraptcards.com%2F",
            "javascript%3Aalert(1)",
            "%zz",
            "",
        }) {
            final SceneViewerLink link = parse(base + fallback + ";end;");
            assertNotNull(fallback, link);
            assertNull(fallback, link.fallbackUrl);
        }
    }

    @Test
    public void requiresLowercaseIntentSchemeAndTheIntentPart() {
        rejected(
            HEAD,
            HEAD + "#",
            HEAD + "#Intent;",
            HEAD + "#Intent;end;",
            HEAD + "#intent;scheme=https;" + ARCORE + ";end;",
            GOOD.replace("intent://", "INTENT://"),
            GOOD.replace("intent://", "Intent://"),
            GOOD.replace("intent://", "intent:"),
            GOOD.replace("intent://", "https://"),
            // A second '#' in a field that is otherwise valid.
            GOOD.replace(";end;", ";S.browser_fallback_url=https://raptcards.com/a#b;end;"),
            GOOD.replace(";end;", ";"),
            GOOD.replace(";end;", ";end;x"),
            "",
            null
        );
    }

    @Test
    public void requiresAnAllowedPackageAndHttps() {
        rejected(
            HEAD + "#Intent;scheme=https;end;",
            HEAD + "#Intent;scheme=https;package=com.evil.app;end;",
            HEAD + "#Intent;scheme=https;package=com.google.ar.core.evil;end;",
            HEAD + "#Intent;scheme=https;package=;end;",
            HEAD + "#Intent;" + ARCORE + ";end;",
            HEAD + "#Intent;scheme=http;" + ARCORE + ";end;",
            HEAD + "#Intent;scheme=content;" + ARCORE + ";end;",
            HEAD + "#Intent;scheme=https;scheme=https;" + ARCORE + ";end;",
            HEAD + "#Intent;scheme=https;" + ARCORE + ";" + GOOGLE_APP + ";end;"
        );
    }

    @Test
    public void refusesEveryOtherIntentField() {
        final String base = HEAD + "#Intent;scheme=https;" + ARCORE + ";";
        rejected(
            base + "component=com.evil/.Main;end;",
            base + "SEL;end;",
            base + "SEL;package=com.evil.app;end;",
            base + "type=text/html;end;",
            base + "launchFlags=0x10000000;end;",
            base + "action=android.intent.action.SEND;end;",
            base + "action=android.intent.action.CALL;end;",
            base + "category=android.intent.category.HOME;end;",
            base + "S.other=1;end;",
            base + "B.flag=true;end;",
            base + "i.count=1;end;",
            base + "sourceBounds=0;end;",
            base + "identifier=x;end;",
            base + "=x;end;",
            base + "noequals;end;"
        );
    }

    @Test
    public void requiresTheExactSceneViewerHost() {
        for (String host : new String[] {
            "evilarvr.google.com",
            "sub.arvr.google.com",
            "arvr.google.com.evil.example",
            "arvr.google.com.",
            "ARVR.google.com",
            "arvr.google.com:443",
            "arvr.google.com:",
            "arvr.google.com:8443",
            "user@arvr.google.com",
            "arvr.google.com@evil.example",
            "evil.example",
            "",
        }) {
            rejected(GOOD.replace("intent://arvr.google.com/", "intent://" + host + "/"));
        }
        rejected(GOOD.replace("arvr.google.com/", "evil.example\\@arvr.google.com/"));
    }

    @Test
    public void requiresTheExactSceneViewerPath() {
        for (String path : new String[] {
            "/scene-viewer/../other",
            "/scene-viewer/..",
            "/scene-viewer/.",
            "/scene-viewer/%2e%2e/other",
            "/scene-viewer/1.2/extra",
            "/scene-viewer/1..2",
            "/scene-viewer/1.",
            "/scene-viewer/",
            "/scene-viewerx",
            "/scene-viewer/abc",
            "/Scene-Viewer/1.2",
            "/other",
            "//scene-viewer/1.2",
            "",
        }) {
            rejected(GOOD.replace("/scene-viewer/1.2", path));
        }
    }

    @Test
    public void requiresOneModelFileOnAnAllowedHost() {
        for (String file : new String[] {
            "file=https%3A%2F%2Fevil.example%2Fgift.glb",
            "file=https%3A%2F%2Fcdn.raptcards.com%2Fgift.glb",
            "file=https%3A%2F%2Fraptcards.com.evil.example%2Fgift.glb",
            "file=https%3A%2F%2Fevil.example%5C%40raptcards.com%2Fgift.glb",
            "file=https%3A%2F%2Fevil.example%40raptcards.com%2Fgift.glb",
            "file=https%3A%2F%2Fraptcards.com%40evil.example%2Fgift.glb",
            "file=http%3A%2F%2Fraptcards.com%2Fgift.glb",
            "file=https%3A%2F%2Fraptcards.com",
            "file=https%3A%2F%2Fraptcards.com%2F",
            "file=https%3A%2F%2Fraptcards.com%2Fgift",
            "file=https%3A%2F%2Fraptcards.com%2Fgift.html",
            "file=https%3A%2F%2Fraptcards.com%2F.glb",
            "file=https%3A%2F%2Fraptcards.com%2Fc%2FSAMPLE",
            "file=https%3A%2F%2Fraptcards.com%2Fe%2FSAMPLE",
            "file=https%3A%2F%2Fraptcards.com%2Fc%2FSAMPLE.glb",
            "file=https%3A%2F%2Fraptcards.com%2Fe%2FSAMPLE.glb",
            "file=https%3A%2F%2Fraptcards.com%2FC%2FSAMPLE.glb",
            "file=https%3A%2F%2Fraptcards.com%3A443%2Fc%2FSAMPLE.glb",
            "file=https%3A%2F%2Fraptcards.com%2Fmodels%2F..%2Fc%2FSAMPLE.glb",
            "file=https%3A%2F%2Fraptcards.com%2F.%2Fc%2FSAMPLE.glb",
            "file=https%3A%2F%2Fraptcards.com%2F%2Fc%2FSAMPLE.glb",
            "file=https%3A%2F%2Fraptcards.com%2F%2563%2FSAMPLE.glb",
            "file=https%3A%2F%2Fraptcards.com%2Fm.glb%3Fx%3D1.glb",
            "file=https%3A%2F%2Fraptcards.com%2Fm.glb%23x.glb",
            "file=https%3A%2F%2Fraptcards.com%3A8443%2Fm.glb",
            "file=content%3A%2F%2Fcom.evil%2Fx",
            "file=file%3A%2F%2F%2Fdata%2Fx",
            "file=%2Fmodels%2Fgift.glb",
            "file=https%3A%2F%2Fraptcards.com%2Fa%20b.glb",
            "file=%zz",
            "file=",
            "nofile=1",
            FILE + "&" + FILE,
            FILE + "&file=https%3A%2F%2Fevil.example%2Fx.glb",
        }) {
            rejected(GOOD.replace(FILE, file));
        }
        rejected(GOOD.replace("?mode=ar_only&" + FILE, ""));
    }

    @Test
    public void rejectsNonPrintableInput() {
        rejected(GOOD.replace("ar_only", "ar only"), GOOD.replace("ar_only", "ar\nonly"), GOOD.replace("ar_only", "ar\u202eonly"), GOOD.replace("ar_only", "ar\\only"));
    }

    @Test
    public void lengthLimitIsExact() {
        final String head = GOOD.substring(0, GOOD.length() - "end;".length()) + "S.browser_fallback_url=";
        final String tail = ";end;";
        final int room = SceneViewerLink.MAX_LENGTH - head.length() - tail.length();
        assertNotNull(parse(head + "a".repeat(room) + tail));
        rejected(head + "a".repeat(room + 1) + tail);
    }

    @Test
    public void rebuildsTheQueryFromParsedValues() {
        final String link = GOOD.replace("mode=ar_only&" + FILE, "title=Caf%C3%A9%20%26%20gift&resizable=false&enable_vertical_placement=true&mode=ar%5Fpreferred&file=https://raptcards.com:443/models/a+1.glb");
        // The '&' in the title is encoded again, so it cannot start a new pair.
        assertEquals(
            "https://arvr.google.com/scene-viewer/1.2?title=Caf%C3%A9%20%26%20gift&resizable=false&enable_vertical_placement=true&mode=ar_preferred&file=https%3A%2F%2Fraptcards.com%2Fmodels%2Fa%2B1.glb",
            parse(link).dataUrl
        );
    }

    @Test
    public void refusesEveryOtherQueryPair() {
        for (String pair : new String[] {
            "link=https%3A%2F%2Fevil.example%2Fphish",
            "link=https%3A%2F%2Fraptcards.com%2Fc%2FSAMPLE",
            "sound=https%3A%2F%2Fevil.example%2Ftrack.mp3",
            "%66ile=https%3A%2F%2Fevil.example%2Fm.glb",
            "fil%65=https%3A%2F%2Fraptcards.com%2Fm.glb",
            "FILE=https%3A%2F%2Fraptcards.com%2Fm.glb",
            "File=https%3A%2F%2Fraptcards.com%2Fm.glb",
            "MODE=ar_only",
            "mode=ar_only",
            "disable_occlusion=true",
            "unknown=1",
            "=1",
            "title",
            "title=",
            "title=https%3A%2F%2Fraptcards.com%2Fc%2FSAMPLE",
            "title=raptcards.com%2Fc%2FSAMPLE",
            "title=a%0Ab",
            "title=a%E2%80%AEb",
            "title=%FF",
            "title=%C0%AF",
            "title=%4",
            "title=" + "a".repeat(81),
            "resizable=1",
            "resizable=TRUE",
            "enable_vertical_placement=",
            "",
        }) {
            rejected(GOOD.replace(FILE, FILE + "&" + pair));
        }
        rejected(GOOD.replace("mode=ar_only", "mode=evil"), GOOD.replace("mode=ar_only&", "&"));
    }

    @Test
    public void modelHostsAreTheExactConfiguredList() {
        final String media = "file=https%3A%2F%2Fmedia.example.com%2Fm.glb";
        assertNull(parse(GOOD.replace(FILE, media)));
        final Set<String> hosts = ModelHosts.with("media.example.com");
        assertNotNull(SceneViewerLink.parse(GOOD, hosts));
        assertNotNull(SceneViewerLink.parse(GOOD.replace(FILE, media), hosts));
        for (String host : new String[] { "x.media.example.com", "xmedia.example.com", "media.example.com.evil.example", "example.com" }) {
            assertNull(host, SceneViewerLink.parse(GOOD.replace(FILE, media.replace("media.example.com", host)), hosts));
        }
        assertNull(SceneViewerLink.parse(GOOD.replace(FILE, "file=https%3A%2F%2Fmedia.example.com%2Fc%2FSAMPLE.glb"), hosts));
    }
}
