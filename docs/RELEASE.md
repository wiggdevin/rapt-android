# Play Store release runbook

Package: `com.zerosum.raptcards`. Minimum Android 6 (API 23), target Android 16 (API 36), which Google Play has required for new apps and updates since 31 August 2026.

## One-time setup

These steps need the Google Play developer account and repository admin rights. None of the values below is ever committed.

### 1. Play Console

1. Create the app with package name `com.zerosum.raptcards` and enrol in Play App Signing (the default).
2. Upload the store listing icon from `resources/play-store-icon-512.png`.
3. Declare camera use in the Data safety form. The shell itself collects nothing; the camera feeds the on-device AR view.
4. The first bundle for a new app must be uploaded by hand in the Play Console. After that the workflow can upload.

### 2. Upload key

Create the upload keystore on a trusted machine, never in this repository:

```
keytool -genkeypair -v -keystore upload.jks -alias rapt-upload -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 upload.jks
```

Keep `upload.jks` in the password manager and the offline backup.

### 3. GitHub protected environment

Create the environment `play-release` (Settings, Environments) with required reviewers and deployment limited to `main` and `v*` tags. Add these environment secrets:

| Secret | Value |
|---|---|
| `RAPT_UPLOAD_KEYSTORE_BASE64` | Base64 of `upload.jks` |
| `RAPT_UPLOAD_KEYSTORE_PASSWORD` | Keystore password |
| `RAPT_UPLOAD_KEY_ALIAS` | Key alias, for example `rapt-upload` |
| `RAPT_UPLOAD_KEY_PASSWORD` | Key password |
| `PLAY_SERVICE_ACCOUNT_JSON` | Optional. JSON key of a Google Cloud service account invited in the Play Console with release permission for this app only. Without it the workflow builds and signs but cannot upload. |

Optional environment variable `RAPT_VERSION_CODE_OFFSET` is added to the workflow run number to form `versionCode`. Leave it unset unless the version code must jump.

### 4. App Links verification

Android only opens `https://raptcards.com/c/*` and `/e/*` in the app after it verifies the site. The site must serve `https://raptcards.com/.well-known/assetlinks.json` with HTTP 200, `Content-Type: application/json` and no redirect.

1. In the Play Console open Setup, App signing, and copy the SHA-256 fingerprint of the **app signing key certificate**.
2. Generate the file:

   ```
   npm run --silent assetlinks -- <app signing SHA-256> > assetlinks.json
   ```

   Add the upload key fingerprint as a second argument if builds installed outside Play should verify too.
3. Publish it from the site repository (`ar-cards/site`, the `raptcards.com` deployment). That change belongs to the site owner, not this repository.
4. Check on a device: `adb shell pm get-app-links com.zerosum.raptcards` should show `raptcards.com: verified`.

Until this file is live, links still open in the browser and the app works when opened from the launcher.

## Cutting a release

1. Bump `version` in `package.json` (this becomes `versionName`) through a normal pull request.
2. Either tag the merge commit `vX.Y.Z` (the tag must match `package.json`), or run the **Android Play Store Release** workflow by hand and choose the track.
3. Approve the `play-release` environment when GitHub asks.
4. The workflow runs typecheck, tests, lint and unit tests, builds the signed bundle, checks the signature and attaches the `.aab` as an artifact.
5. With upload on, the bundle goes to the chosen track. Tags upload to `internal` as a `draft`. Promote it in the Play Console after testing.

`versionCode` is the workflow run number plus the offset, so it rises on every run without a commit.

## Checks before promoting to production

- Install from the internal track on a phone with ARCore and one without.
- Open a card link from another app (messages, mail): it should open in Rapt cARds, on the card.
- Scan a printed card with the system camera: same.
- Open a card and allow the camera when asked. Deny it once and confirm the page still works.
- Tap the AR button: Scene Viewer should open, and return to the app on back.
- Turn on aeroplane mode and open the app: the offline page appears with a retry link.

## Rollback

Play cannot unpublish a version code. Halt the staged rollout in the Play Console, then ship a new release from the last good commit; the higher run number gives it a higher `versionCode`.
