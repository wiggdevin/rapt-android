# Play Store release runbook

Package: `com.zerosum.raptcards`. Minimum Android 6 (API 23), target Android 16 (API 36), which Google Play has required for new apps and updates since 31 August 2026.

## One-time setup

These steps need the Google Play developer account and repository admin rights. Never commit a keystore, a password, a service account key or any other private material from these steps: this repository is public.

### 1. Play Console

1. Create the app with package name `com.zerosum.raptcards` and enrol in Play App Signing (the default).
2. Upload the store listing icon from `resources/play-store-icon-512.png`.
3. Fill in the Data safety form for the whole experience, not only the wrapper. The app loads the `raptcards.com` storefront, so the declaration must cover everything the site collects through it. Take the list from the live site and its privacy policy, and keep these apart:
   - **Live AR frames.** The page reads the camera to find the card. The shell does not store or send these frames; what the page does with them must be confirmed against the player that ships.
   - **Photos chosen or taken for a personalized card.** A file input in the page opens Android's file picker, for one file or several and for whatever types the input accepts. An input marked `capture` that accepts `image/*` or `video/*` tries a camera app first. If the person refuses the camera permission, the input gets nothing. If no camera app answers, the file picker opens instead; from Android 11 only the camera apps that came with the phone answer. On Android 6, a video input opens the photo camera. A photo taken this way is saved as a JPEG in the app's own `Pictures` folder on external storage and handed to the page, which can upload it. Other apps with the storage permission can read that folder on Android 9 and earlier, some still can on Android 10, and from Android 11 none can. The shell does not delete the file; uninstalling the app does. A captured video is stored wherever the camera app puts it. Uploaded files are collected data.
   - **Order and account data.** Name, email, delivery address, purchase history, and anything else the site asks for.
   - **Native code.** No analytics, no crash reporting, no advertising ID, no location, no microphone.
4. The first bundle for a new app must be uploaded by hand in the Play Console. Once sections 2 and 3 below are done, build it with this workflow (a manual run with upload off) and upload that one, so that its `versionCode` is part of the same numbering. After that the workflow can upload.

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

Custody: the owner's vault holds the copy of record of the keystore file and its passwords. Move `upload.jks` there and delete the local copy. The environment secrets are working copies for signing. GitHub does not show them again, so they are no backup, and a key that exists only in GitHub is a setup fault. Do not keep other copies on laptops, drives or chat. If the upload key is lost or exposed, Play App Signing lets you register a new one through Play Console support.

### 3. GitHub protected environment

**Do this step before storing any credential, the upload key included.** The workflow releases only from a manual run on `main`, but GitHub runs the workflow file of whatever ref a run starts from, and another branch, a tag or an older commit can carry one without that check. These settings must be in place before that protection means anything:

1. Create the environment `play-release` (Settings, Environments) with a required reviewer.
2. Limit its deployments to the branch `main`, and allow no tags. A run started from any other ref then cannot reach the environment's secrets.
3. Add a tag ruleset (Settings, Rules) for `v*` so that only the owner can create, move or delete those tags. They record what was released.

Before approving a run, the reviewer checks that it was started by hand from `main`, and that the commit it started from is on `main` and contains `android/version-code-offset.txt` (a commit without it predates the version-code checks). If any of that is not so, reject the run whatever its log says: the commit could have changed the workflow or the scripts that do the checking. If more than one run is waiting for approval, approve the oldest first, and never a run older than one that has already uploaded.

Only then add these environment secrets:

| Secret | Value |
|---|---|
| `RAPT_UPLOAD_KEYSTORE_BASE64` | Base64 of `upload.jks` |
| `RAPT_UPLOAD_KEYSTORE_PASSWORD` | Keystore password |
| `RAPT_UPLOAD_KEY_ALIAS` | Key alias, for example `rapt-upload` |
| `RAPT_UPLOAD_KEY_PASSWORD` | Key password |
| `PLAY_SERVICE_ACCOUNT_JSON` | Optional. JSON key of a Google Cloud service account invited in the Play Console with release permission for this app only. Without it the workflow still builds, signs and attaches the bundle, but a run with **upload** on then fails. |

`versionCode` is the release workflow's run number plus the number in `android/version-code-offset.txt`. The workflow reads that file, so there is nothing to set in GitHub. To make the code jump, raise the number (at most nine digits) through a pull request. Never lower it. Check such a change carefully: every valid number that reaches the history of `main` counts, even one never released. An invalid value blocks releases only until a later commit on `main` puts a valid one back.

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

**Submission gate.** Checkout runs in the browser, and the buyer gets back into the app only through an address the app claims. Do not submit the app until this file is live and verified, the app claims the page that checkout returns to, and `https://raptcards.com/order-status/` answers with the order look-up.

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

**A release is a manual run on `main`.** A tag starts nothing. Before the signing job can start, a job that has no signing or Play credentials checks that the run was started by hand from `main`, that the commit is in the history of `main`, and that its version-code offset is the highest `main` has had. Those are the checks of the commit the run started from, so what keeps older checks out is the environment's branch limit (section 3). The signing job builds exactly the commit that was checked. Whether what is in `main` was reviewed depends on how `main` is protected and on the reviewer, not on this check.

1. Bump `version` in `package.json` (this becomes `versionName`) through a normal pull request.
2. Run the **Android Play Store Release** workflow by hand from `main`. Choose the track, and turn **upload** on to send the bundle to Play (off builds and signs only). Keep one release run open at a time: start the next only when the last has finished or been rejected.
3. Approve the `play-release` environment when GitHub asks.
4. The workflow runs typecheck, tests, lint and unit tests, builds the signed bundle, checks the release APK (its `versionCode` included) and the bundle's signature, and attaches the `.aab` as an artifact.
5. With **upload** on, the bundle goes to the chosen track, `internal` and `draft` unless you choose otherwise. The upload needs the Play credentials, and Play can still refuse it; the signed `.aab` stays attached to the run either way. Promote the release in the Play Console after testing.
6. After a release succeeds, record it: tag the released commit `v` followed by the version in `package.json` (version `1.2.0` is tagged `v1.2.0`).

**What the version-code checks promise.** For one run of the current workflow: the signed build carries that run's number plus the committed offset, and that offset was not below one `main` had had when the run was checked. No new commit is needed to get a new code. The checks do not put releases in ascending order. A run gets its number when it is started, not when it uploads, and nothing compares its code with the codes already released. That is why there is one run at a time and the oldest is approved first. Play refuses a code that has been used before, which is the last backstop; do not count on it to catch a lower one.

**Releases come from this one workflow.** GitHub numbers the runs of each workflow separately, starting at 1. A second workflow, a renamed copy of `.github/workflows/android-release.yml`, or a bundle built and uploaded by hand is numbered apart from it, and neither check can see that. Do not add one.

If it has happened anyway, raise the offset before the next release to at least the highest code Play has. Check first that this is possible: the offset file takes at most 999999999, and Play takes at most 2100000000. If Play's highest code is above 999999999, this numbering cannot continue until the limit in `scripts/version-code.mjs` is changed through a reviewed pull request.

Do not use **Re-run jobs** on a release run. A re-run keeps the run number, so it would reuse that run's `versionCode`. The workflow refuses a re-run before it computes a code or signs anything. If a run fails, fix the cause and start a new run from `main`.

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

Play cannot unpublish a version code. Halt the staged rollout in the Play Console, then release a fix from `main`: revert the bad change in a pull request that also bumps `version` in `package.json`, merge it, and run the workflow from `main` as above. The new run has a higher run number than every earlier run of this workflow, so while the offset is not lowered its `versionCode` is higher than theirs; it is not compared with what Play holds. A revert must leave the number in `android/version-code-offset.txt` as it is.
