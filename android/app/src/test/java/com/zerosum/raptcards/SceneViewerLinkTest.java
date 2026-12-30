package com.zerosum.raptcards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class SceneViewerLinkTest {

    private static final String FILE = "file=https%3A%2F%2Fraptcards.com%2Fmodels%2Fgift.glb";
    private static final String HEAD = "intent://arvr.google.com/scene-viewer/1.2?mode=ar_only&" + FILE;
    private static final String GOOGLE_APP = "package=com.google.android.googlequicksearchbox";
    private static final String ARCORE = "package=com.google.ar.core";
    private static final String VIEW = "action=android.intent.action.VIEW";
    private static final String GOOD = HEAD + "#Intent;scheme=https;" + ARCORE + ";" + VIEW + ";end;";

    private static void rejected(String... raws) {
        for (String raw : raws) {
            assertNull(String.valueOf(raw), SceneViewerLink.parse(raw));
        }
    }

    @Test
    public void parsesTheLinkTheWebPlayerEmits() {
        final SceneViewerLink link = SceneViewerLink.parse(GOOD);
        assertNotNull(link);
        assertEquals("https://arvr.google.com/scene-viewer/1.2?mode=ar_only&" + FILE, link.dataUrl);
        assertEquals("com.google.ar.core", link.targetPackage);
        assertNull(link.fallbackUrl);
    }

    @Test
    public void acceptsBothGooglePackagesAndVersionForms() {
        assertEquals("com.google.android.googlequicksearchbox", SceneViewerLink.parse(HEAD + "#Intent;scheme=https;" + GOOGLE_APP + ";end;").targetPackage);
        assertNotNull(SceneViewerLink.parse(HEAD + "#Intent;scheme=https;" + ARCORE + ";end"));
        assertNotNull(SceneViewerLink.parse(HEAD.replace("/1.2", "/1.0") + "#Intent;scheme=https;" + ARCORE + ";end;"));
        assertNotNull(SceneViewerLink.parse(HEAD.replace("/1.2", "") + "#Intent;scheme=https;" + ARCORE + ";end;"));
        assertNotNull(SceneViewerLink.parse(HEAD + "#Intent;scheme=https;" + ARCORE + ";category=android.intent.category.BROWSABLE;end;"));
    }

    @Test
    public void keepsOnlyAFallbackOnTheRaptSite() {
        final String base = HEAD + "#Intent;scheme=https;" + ARCORE + ";S.browser_fallback_url=";
        assertEquals("https://raptcards.com/c/abc", SceneViewerLink.parse(base + "https%3A%2F%2Fraptcards.com%2Fc%2Fabc;end;").fallbackUrl);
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
            final SceneViewerLink link = SceneViewerLink.parse(base + fallback + ";end;");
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
            GOOD + "#x",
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
        rejected(GOOD.replace("ar_only", "ar only"), GOOD.replace("ar_only", "ar\nonly"), GOOD.replace("ar_only", "ar\u202eonly"), GOOD.replace("ar_only", "ar\\only"), GOOD + "x".repeat(9000));
    }
}
