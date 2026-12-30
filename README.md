# rapt-android

Rapt cARds for Android: a thin Capacitor 7 shell around `https://raptcards.com`. The storefront, card player and Web AR all stay on the web; this repository holds only the native wrapper and its release pipeline.

**This repository is public. It holds no secrets, keystores or customer data.** See [AGENTS.md](AGENTS.md).

## What the shell does

| Area | Behaviour | Where |
|---|---|---|
| Web content | Loads `https://raptcards.com`. HTTPS only, no cleartext, navigation limited to `raptcards.com` and its subdomains. A bundled page shows when a page fails to load; its "Try again" reopens the page that failed. | `capacitor.config.ts`, `www/` |
| App Links | Verified links for `https://raptcards.com/c/*` (card scans) and `https://raptcards.com/e/*` (entitlements) open that exact page in the app, on cold start and while running. | `AndroidManifest.xml`, `DeepLinkRouter.java`, `RaptShellPlugin.java` |
| Camera and Web AR | The `CAMERA` permission is declared, and Capacitor turns the page's `getUserMedia` request into the Android runtime prompt. Camera and ARCore hardware are optional, so every device can install. | `AndroidManifest.xml` |
| AR fallback | Android WebView has no WebXR, so the web player falls back to Google Scene Viewer through an `intent://` link. The shell launches Scene Viewer links and refuses every other `intent:` link. | `IntentLinkPolicy.java`, `RaptShellPlugin.java` |
| Icons and splash | The shipped app icon artwork, resized into every density. This repository's sources contain no SVG, vector or shape drawables (AndroidX libraries bundle their own inside the APK). | `resources/`, `scripts/generate-android-assets.py` |
| Release | Signed Android App Bundle built in a protected GitHub environment, optional upload to Google Play. | `.github/workflows/android-release.yml`, [docs/RELEASE.md](docs/RELEASE.md) |

## Commands

Node 22.18 or newer (CI uses 24), JDK 21 and the Android SDK (platform 36) for the Gradle steps.

| Command | What it does |
|---|---|
| `npm ci --ignore-scripts` | Install dependencies. |
| `npm run typecheck` | Type-check the Capacitor config, scripts and tests. |
| `npm test` | Config, manifest, asset, workflow and secret-hygiene tests. |
| `npm run build` | `cap sync android`: copy `www/` and the config into the native project. |
| `npm run android:test` | JVM unit tests for the link rules. |
| `npm run android:lint` | Android lint. |
| `npm run android:debug` | Debug APK at `android/app/build/outputs/apk/debug/`. |
| `npm run android:bundle` | Release bundle. Unsigned unless the signing variables are set. |
| `node scripts/verify-apk.mjs <apk>` | Check a built APK: package, SDK levels, App Links, permissions. |
| `npm run assetlinks -- <SHA-256>` | Print the `assetlinks.json` that verifies App Links. |
| `npm run assets` | Regenerate icons and splash images from `resources/icon.png`. |

Run `npm run typecheck && npm test && npm run build` before opening a pull request.

## CI

`.github/workflows/ci.yml` runs on every pull request and on `main`:

1. `verify`: install with `--ignore-scripts`, typecheck, tests, `cap sync`, and a check that the committed native project matches what `cap sync` generates.
2. `android`: Gradle unit tests, lint, debug APK, unsigned release APK and bundle, then `verify-apk.mjs` against both built APKs (the release one must not be debuggable). The debug APK and reports are uploaded as an artifact.

`secret-scan.yml` runs gitleaks on every commit. CI never reads a secret. Every action in every workflow is pinned to a commit SHA.

## Layout

```
capacitor.config.ts     Capacitor configuration (source of truth)
www/                    Bundled first-paint and offline pages
android/                Native Android project (committed)
resources/              Source artwork and its provenance
scripts/                Asset generation, asset links, APK verification
tests/                  Node tests (config, manifest, assets, workflows)
docs/RELEASE.md         Play Store release runbook
```
