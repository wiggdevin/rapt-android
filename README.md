# rapt-android

Rapt cARds for Android: a thin Capacitor 7 shell around `https://raptcards.com`. The storefront, card player and Web AR all stay on the web; this repository holds only the native wrapper and its release pipeline.

**This repository is public. It holds no secrets, keystores or customer data.** See [AGENTS.md](AGENTS.md).

## What the shell does

| Area | Behaviour | Where |
|---|---|---|
| Web content | Loads `https://raptcards.com`. HTTPS only, no cleartext. Only `raptcards.com` itself loads in the app; other https links, subdomains included, open in the browser, and every other scheme is blocked. A bundled page shows when a page fails to load; its "Try again" reopens the page that failed. In an embedded frame the app refuses pages from other hosts, but it cannot see a server redirect, so the site needs its own `frame-src` policy too. A frame cannot take itself to another app (see [Embedded frames](#embedded-frames)). | `capacitor.config.ts`, `NavigationPolicy.java`, `NavigationHandler.java`, `RetryMemory.java`, `www/` |
| App Links | Verified links for `https://raptcards.com/c/*` (card scans) and `https://raptcards.com/e/*` (entitlements) open that page in the app, on cold start and while running. Only one-segment codes (`A-Z a-z 0-9 _ -`) are accepted; query and fragment are dropped. `/order-status`, where checkout returns the buyer, opens too: it keeps a well-formed `session_id` and nothing else, and without one shows the order look-up. | `AndroidManifest.xml`, `DeepLinkRouter.java`, `MainActivity.java` |
| Camera and Web AR | The `CAMERA` permission is declared, and the shell turns the page's `getUserMedia` request, or a photo or video capture input, into the Android runtime prompt. Camera and ARCore hardware are optional, so every device can install. Only the exact origin `https://raptcards.com` gets the camera; microphone and location are always denied. Only one camera prompt is up at a time, and anything else that needs the camera meanwhile gets nothing. A yes is given only while the app holds the permission and never for a prompt that Android cancelled, and a cancelled request or an earlier screen's prompt answers nobody. | `CameraPolicy.java`, `RaptWebChromeClient.java` |
| AR fallback | Android WebView has no WebXR, so the web player falls back to Google Scene Viewer through an `intent://` link. The shell rebuilds that link from validated parts and refuses every other `intent:` link. Unknown query keys refuse the link, and a card link can never be passed as the model. Models load from `raptcards.com`, plus one media host if `RAPT_MEDIA_HOST` is set at build time. | `SceneViewerLink.java`, `ModelHosts.java` |
| Photos | The page can offer the system photo picker or the camera app through a file input. A photo taken this way is saved as a JPEG in the app's own `Pictures` folder on external storage and given to the page. Other apps with the storage permission can read that folder on Android 9 and earlier, and some still can on Android 10. | Capacitor, `file_paths.xml` |
| Lock-down | Capacitor's cookie and HTTP objects are removed from the page, and its three built-in plugins (cookies, HTTP, and the one that can move or save the bundled pages' folder) are replaced with empty ones. A folder saved earlier is forgotten at start. File and content addresses, location and third-party cookies are off. On a WebView older than version 83 the app shows the bundled error page instead of the site. Its "Try again" opens the home page in the browser; a card or entitlement link that was followed into the app is not carried over. The checkout return is carried over: a plain native screen has a button that sends the order address to an app that opens any https address. This app does not, so it is not handed its own link back. The phone decides which app answers. | `RaptShellPlugin.java`, `EmptyPlugins.java`, `RaptWebViewClient.java`, `OldWebViewScreen.java` |
| Native plugins | None beyond the Capacitor runtime, whose own three are empty here (see Lock-down): the site calls none. A plugin is callable from the page, so add one only together with the page that uses it, and name that page here. | `package.json` |
| Icons and splash | The shipped app icon artwork, resized into every density. This repository's sources contain no SVG, vector or shape drawables (AndroidX libraries bundle their own inside the APK). | `resources/`, `scripts/generate-android-assets.py` |
| Release | Signed Android App Bundle built in a protected GitHub environment, optional upload to Google Play. | `.github/workflows/android-release.yml`, [docs/RELEASE.md](docs/RELEASE.md) |

### Which addresses the app checks

- An address that comes from outside the app (a tapped link) is checked and rebuilt before anything loads.
- An order-status address that the app opens by itself ("Try again", or a screen that Android rebuilds) goes through the same check first.
- A page on `raptcards.com` that moves to another `raptcards.com` address is the site's own business. The app does not rewrite or refuse it.

### Embedded frames

An embedded frame should show only the site itself, `about:blank` and `about:srcdoc`, and a payment page never belongs in one. The app refuses other hosts but cannot see a server redirect, so the rule also depends on the site's own `frame-src` policy. Two hooks in `RaptWebViewClient.java` apply the app's part. This is what they see on the Android 14 emulator, WebView 113.0.5672.136 (31 December 2026):

| What happens in a frame | Which hook sees it | Result |
|---|---|---|
| A page from another host: `iframe`, `object`, `embed`, nested, opened by script or by a form sent with POST | `shouldInterceptRequest` | An empty 403. The page does not run. |
| A page from the site | `shouldInterceptRequest` | It loads. |
| An image, stylesheet, script, fetch or 3D model, from any host | `shouldInterceptRequest` | It loads. |
| `about:blank`, `about:srcdoc` | Neither | They load. |
| The frame sends itself to `tel:`, `intent:` or a Scene Viewer link | `shouldOverrideUrlLoading` | Refused. |
| A tapped link aimed at the whole page (`_top` or `_blank`) | `shouldOverrideUrlLoading`, as a main-frame load | The main-frame rules apply: another site opens in the browser. |
| The server of an allowed page redirects the frame to another host | Neither sees the second address | **It loads.** Only the site's own `frame-src` policy stops this. |

`shouldInterceptRequest` tells a page from a file by the `Upgrade-Insecure-Requests` header. This WebView reported it on every page in a frame and on none of the files. Phones run newer WebViews, which have not been tested. If one did not report the header, the app would not refuse the frame, so the site needs its `frame-src` policy either way.

## Commands

Node 22.18 or newer (CI uses 24), JDK 21 and the Android SDK (platform 36) for the Gradle steps.

| Command | What it does |
|---|---|
| `npm ci --ignore-scripts` | Install dependencies. |
| `npm run typecheck` | Type-check the Capacitor config, scripts and tests. |
| `npm test` | Config, manifest, asset, workflow and secret-hygiene tests. |
| `npm run build` | `cap sync android`: copy `www/` and the config into the native project. |
| `npm run android:test` | JVM unit tests for the link rules. |
| `cd android && ./gradlew :app:connectedDebugAndroidTest` | Instrumented tests. Needs a device or emulator, Android 12 or newer for all of them except `OldWebViewTest`, which needs Android 8 to 10 with a WebView older than 83. |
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
3. `instrumented`: the tests in `android/app/src/androidTest`, except `OldWebViewTest`, on an Android 14 emulator. WebView traffic never reaches the site in this job, because it goes to a closed port or to a test's own server on the emulator. The rest of the emulator is not cut off. A second step reads the XML reports and fails the job unless every test class it names ran a test and only the skip it names was skipped.
4. `old-webview`: `OldWebViewTest` alone on an Android 10 emulator, whose WebView is older than the minimum of 83. It fails, and does not skip, if that image ever ships a newer one. A second step reads the XML reports and fails the job unless all three of its tests ran and passed.

`secret-scan.yml` runs gitleaks on every commit. CI reads no credential that we create or store. It uses only the job token GitHub issues to every run, which is read-only: the repository's contents and metadata, and for the secret scan its pull requests. Every action in every workflow is pinned to a commit SHA.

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
