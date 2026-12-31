# Rapt Android Thin Native Shell (PUBLIC REPO — ZERO SECRETS EVER)

1. THIS REPOSITORY IS PUBLIC. ZERO signing keystores (`.jks`/`.keystore`), Google Play service-account JSONs, or API secrets may EVER be committed. Release signing runs exclusively in GitHub Actions Protected Environments.
2. Wraps `https://raptcards.com` in a thin native shell that adds verified App Links, camera access for Web AR, the system photo picker and a Google Scene Viewer fallback. All UI and storefront logic stays on the web. There is no native share sheet, haptics or notifications: the site calls none of them.
3. No direct pushes to `main` after bootstrap. Feature work lands via PR after cross-family audit and green CI.

## Working here

- Gate before every pull request: `npm run typecheck && npm test && npm run build`. CI also runs the Gradle unit tests, lint, builds and the instrumented tests on an emulator.
- `capacitor.config.ts` is the source of truth; `npm run build` copies it into `android/`. Do not hand-edit generated files (`capacitor.settings.gradle`, `app/capacitor.build.gradle`).
- App Link paths live in three places that must agree: `AndroidManifest.xml`, `DeepLinkRouter.java` and `scripts/verify-apk.mjs`. Every link, navigation or camera rule is a pure-Java class with a decision-table test; the Android side is tested with Robolectric in `AndroidWiringTest`. The tests fail if they drift.
- No drawn graphics: icons and splash come from `resources/icon.png` through `npm run assets`. No SVG, vector or shape drawables.
- Release steps and the secrets the protected environment needs: `docs/RELEASE.md`.
