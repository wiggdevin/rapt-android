# Play Store release runbook

Package: `com.zerosum.raptcards`. Minimum Android 6 (API 23), target Android 16 (API 36), which Google Play has required for new apps and updates since 31 August 2026.

## One-time setup

These steps need the Google Play developer account and repository admin rights. None of the values below is ever committed.

### 1. Play Console

1. Create the app with package name `com.zerosum.raptcards` and enrol in Play App Signing (the default).
2. Upload the store listing icon from `resources/play-store-icon-512.png`.
3. Fill in the Data safety form for the whole experience, not only the wrapper. The app loads the `raptcards.com` storefront, so the declaration must cover everything the site collects through it. Take the list from the live site and its privacy policy, and keep these apart:
   - **Live AR frames.** The page reads the camera to find the card. The shell does not store or send these frames; what the page does with them must be confirmed against the player that ships.
   - **Photos chosen or taken for a personalized card.** A file input in the page opens the system photo picker or the camera app. A photo taken this way is saved as a JPEG in the app's private `Pictures` folder and handed to the page, which can upload it. The shell does not delete that file; uninstalling the app does. Uploaded photos are collected data.
   - **Order and account data.** Name, email, delivery address, purchase history, and anything else the site asks for.
   - **Native code.** No analytics, no crash reporting, no advertising ID, no location, no microphone.
4. The first bundle for a new app must be uploaded by hand in the Play Console. After that the workflow can upload.

### 2. Upload key

Create the upload keystore on a trusted machine, never in this repository. Run this in a directory outside any git checkout:

```
keytool -genkeypair -v -keystore upload.jks -alias rapt-upload -keyalg RSA -keysize 4096 -validity 10000
```

Send it straight into the environment secret. This never prints the keystore, and works on macOS and Linux (finish the settings in step 3 first):

```
base64 < upload.jks | tr -d '\n' | gh secret set RAPT_UPLOAD_KEYSTORE_BASE64 --env play-release --repo wiggdevin/rapt-android
```

Set the three other signing secrets the same way with `gh secret set NAME --env play-release --repo wiggdevin/rapt-android`, which prompts for the value without echoing it.

Custody: the keystore file and its passwords live in one place, the company password manager entry "Rapt Android upload key". Move `upload.jks` into that entry as an attachment and delete the local copy. Do not keep copies on laptops, drives or chat. If the upload key is lost or exposed, Play App Signing lets you register a new one through Play Console support.

### 3. GitHub protected environment

**Do this step before storing any credential, the upload key included.** The workflow refuses a commit that is not in `main`, but a tagged commit could carry a changed workflow without that check. Only these settings stop that:

1. Create the environment `play-release` (Settings, Environments) with a required reviewer.
2. Limit its deployments to the branch `main` and to tags matching `v*`.
3. Add a tag ruleset (Settings, Rules) for `v*` so that only the owner can create, move or delete those tags.

Only then add these environment secrets:

| Secret | Value |
|---|---|
| `RAPT_UPLOAD_KEYSTORE_BASE64` | Base64 of `upload.jks` |
| `RAPT_UPLOAD_KEYSTORE_PASSWORD` | Keystore password |
| `RAPT_UPLOAD_KEY_ALIAS` | Key alias, for example `rapt-upload` |
| `RAPT_UPLOAD_KEY_PASSWORD` | Key password |
| `PLAY_SERVICE_ACCOUNT_JSON` | Optional. JSON key of a Google Cloud service account invited in the Play Console with release permission for this app only. Without it the workflow builds and signs but cannot upload. |

Optional environment variable `RAPT_VERSION_CODE_OFFSET` is added to the workflow run number to form `versionCode`. Leave it unset unless the version code must jump.

Optional environment variable `RAPT_MEDIA_HOST` is the one extra host 3D models may be loaded from, as an exact lowercase host name. Unset means `raptcards.com` alone. The build fails on a scheme, port, path, list or wildcard.

### 4. App Links verification

Android only opens `https://raptcards.com/c/*`, `/e/*` and `/order-status` (the checkout return) in the app after it verifies the site. One `assetlinks.json` covers all of them: it names the app and its certificate, and the paths come from the app's manifest. The site must serve `https://raptcards.com/.well-known/assetlinks.json` with HTTP 200, `Content-Type: application/json` and no redirect.

1. In the Play Console open Setup, App signing, and copy the SHA-256 fingerprint of the **app signing key certificate**.
2. Generate the file:

   ```
   npm run --silent assetlinks -- <app signing SHA-256> > assetlinks.json
   ```

   Add the upload key fingerprint as a second argument if builds installed outside Play should verify too.
3. Publish it from the site repository (`ar-cards/site`, the `raptcards.com` deployment). That change belongs to the site owner, not this repository.
4. Check on a device: `adb shell pm get-app-links com.zerosum.raptcards` should show `raptcards.com: verified`.

**Submission gate.** Checkout runs in the browser and returns the buyer through an App Link, so do not submit the app until this file is live and verified, and `https://raptcards.com/order-status/` answers with the order look-up.

Until this file is live, links still open in the browser and the app works when opened from the launcher.

### 5. Checkout return

Checkout opens in the browser. The site gives Stripe Checkout these addresses:

| Stripe setting | Address | Opens in |
|---|---|---|
| `success_url` | `https://raptcards.com/order-status/?session_id={CHECKOUT_SESSION_ID}` | the app |
| `cancel_url` | `https://raptcards.com/cart/` | the browser (the app does not claim it) |

From an `/order-status` link the app keeps one value, `session_id`, and only when it looks like a Checkout session id (`cs_test_...` or `cs_live_...`). It drops every other query value and the fragment. With no usable session id it opens `https://raptcards.com/order-status/` alone, so **the site must show "look up my order" there**, not an error.

The app rebuilds the address the same way when it reloads it by itself ("Try again", or a screen that Android rebuilds), so the `/order-status/` page must work with `session_id` alone. The site's own navigations within `raptcards.com` are left as they are.

The page must also work in the browser. Android opens the app only when the browser hands the link over, and Chrome may keep a redirect that no tap caused. If testing shows that, give the page an "Open in the app" button with an `intent://` link that names the package `com.zerosum.raptcards` and has a browser fallback. Hide that button inside the app (`window.Capacitor?.isNativePlatform()` is true there), because the app blocks `intent:` links other than Scene Viewer.

Known limit: a phone whose System WebView is older than version 83 cannot show the site in the app. The return then shows a plain screen whose button sends the same order-status address, with its session id, to an app that opens any https address. This app does not, so it is not handed the link back (checked on the Android 10 emulator image). The phone decides which app answers: the request names no browser. The browser may be as old as the WebView, so the `/order-status/` page should work in an old one. Serve `/order-status/?session_id=...` directly, with no server redirect (a trailing-slash redirect included): an old Chrome can hand a redirected address back to the app, which shows the same screen again. Check the real page from such a phone. Card and entitlement links on such a phone still land on the "did not load" page.

## Cutting a release

**Only reviewed `main` is released.** Before the signing job can start, a job with no access to secrets checks that the commit is already in the history of `main`, that a tag matches the version in `package.json`, and that a manual run was started from `main`. The signing job builds exactly the commit that was checked.

1. Bump `version` in `package.json` (this becomes `versionName`) through a normal pull request.
2. Either tag the merge commit `vX.Y.Z` (the tag must match `package.json`), or run the **Android Play Store Release** workflow by hand from `main` and choose the track.
3. Approve the `play-release` environment when GitHub asks.
4. The workflow runs typecheck, tests, lint and unit tests, builds the signed bundle, checks the signature and attaches the `.aab` as an artifact.
5. With upload on, the bundle goes to the chosen track. Tags upload to `internal` as a `draft`. Promote it in the Play Console after testing.

`versionCode` is the workflow run number plus the offset, so it rises on every new run without a commit.

Do not use **Re-run jobs** on a release run. A re-run keeps the same run number and so the same `versionCode`, which Play rejects once that code has been uploaded. The workflow refuses re-runs for this reason. If a run fails, fix the cause and start a new run (a fresh dispatch, or a new tag).

## Checks before promoting to production

- Install from the internal track on a phone with ARCore and one without.
- Open a card link from another app (messages, mail): it should open in Rapt cARds, on the card.
- Scan a printed card with the system camera: same.
- Buy with a Stripe test card, starting in the app. After paying, the app should open on the order status. If it stays in the browser, note the phone and browser (see "Checkout return").
- Open a card and allow the camera when asked. Deny it once and confirm the page still works.
- Tap the AR button: Scene Viewer should open, and return to the app on back.
- Turn on aeroplane mode and open a card link: the error page appears. Turn it off and tap "Try again": the same card opens.
- Request `https://raptcards.com/order-status/`, alone and with a `?session_id=cs_test_...` value: both answer 200 with no redirect, and the page offers the order look-up. The old WebView screen sends buyers there.
- On a phone with a System WebView older than 83 and Chrome as its browser, come back from checkout and tap "Look up my order": Chrome opens the order page and the app does not come back.

## Dependency advisories

`npm audit` reported high-severity advisories in `tar` 7, used by `@capacitor/cli`. It was not reachable with untrusted input: the CLI only unpacks two templates shipped inside its own lockfile-pinned package, on a developer machine or in CI, and `tar` is not in the app. `package.json` still overrides it to the patched version 8. Drop the override when the CLI asks for `tar` 8 itself.

## Rollback

Play cannot unpublish a version code. Halt the staged rollout in the Play Console, then ship a new release from the last good commit; the higher run number gives it a higher `versionCode`.
