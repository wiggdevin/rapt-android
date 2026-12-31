import assert from "node:assert/strict";
import { test } from "node:test";
import { read } from "./helpers.mjs";

const variables = read("android/variables.gradle");
const appGradle = read("android/app/build.gradle");

/** @param {string} name */
const sdk = (name) => Number(variables.match(new RegExp(`${name} = (\\d+)`))?.[1]);

test("SDK levels meet the Google Play floor", () => {
  assert.equal(sdk("minSdkVersion"), 23);
  assert.ok(sdk("targetSdkVersion") >= 36, "Google Play requires targetSdk 36 or newer");
  assert.ok(sdk("compileSdkVersion") >= sdk("targetSdkVersion"));
});

test("application id and namespace match the Capacitor app id", () => {
  assert.match(appGradle, /namespace "com\.zerosum\.raptcards"/);
  assert.match(appGradle, /applicationId "com\.zerosum\.raptcards"/);
});

test("version comes from package.json and CI, not hard-coded values", () => {
  assert.match(appGradle, /versionName raptVersionName/);
  assert.match(appGradle, /versionCode raptVersionCode/);
  assert.match(appGradle, /System\.getenv\('RAPT_VERSION_CODE'\)/);
  assert.match(JSON.parse(read("package.json")).version, /^\d+\.\d+\.\d+$/);
});

test("release signing reads only environment variables", () => {
  for (const name of ["RAPT_UPLOAD_KEYSTORE_FILE", "RAPT_UPLOAD_KEYSTORE_PASSWORD", "RAPT_UPLOAD_KEY_ALIAS", "RAPT_UPLOAD_KEY_PASSWORD"]) {
    assert.match(appGradle, new RegExp(`System\\.getenv\\('${name}'\\)`));
  }
  assert.doesNotMatch(appGradle, /(storePassword|keyPassword)\s+['"]/, "no literal passwords");
  assert.doesNotMatch(appGradle, /storeFile\s+file\(['"]/, "no literal keystore path");
  assert.doesNotMatch(appGradle, /debuggable\s+true/);
});

test("the media host for 3D models is one exact name from the build environment", () => {
  assert.match(appGradle, /System\.getenv\('RAPT_MEDIA_HOST'\) \?: ''/);
  assert.match(appGradle, /throw new GradleException\('RAPT_MEDIA_HOST/);
  assert.match(read(".github/workflows/android-release.yml"), /RAPT_MEDIA_HOST: \$\{\{ vars\.RAPT_MEDIA_HOST \}\}/);
  // The configured value, and nothing else, is what the app is built with.
  assert.ok(appGradle.includes('buildConfigField "String", "MEDIA_HOST", "\\"${raptMediaHost}\\""'), "MEDIA_HOST is not the configured host");
});

test("the build refuses the same media hosts as the app", () => {
  const build = appGradle.match(/raptMediaHost ==~ \/(.+?)\/\)/)?.[1];
  const app = read("android/app/src/main/java/com/zerosum/raptcards/ModelHosts.java").match(/Pattern\.compile\("\^(.+?)\$"\)/)?.[1];
  assert.ok(build && app, "could not find both host patterns");
  assert.equal(app.replaceAll("\\\\", "\\"), build);

  // Groovy's ==~ matches the whole value.
  const accepts = (/** @type {string} */ host) => new RegExp(`^(?:${build})$`).test(host);
  for (const host of ["media.example.com", "a-b.c1.example.io"]) assert.ok(accepts(host), host);
  for (const host of ["Media.example.com", "media.example.COM", "*.example.com", ".example.com", "example.com.", "https://media.example.com", "media.example.com/", "media.example.com:443", "a.example.com,b.example.com", "user@media.example.com", "localhost", "192.0.2.1", "-a.example.com", "a-.example.com", " "]) {
    assert.ok(!accepts(host), host);
  }
});

test("the Gradle wrapper downloads only from services.gradle.org with validation on", () => {
  const wrapper = read("android/gradle/wrapper/gradle-wrapper.properties");
  assert.match(wrapper, /^distributionUrl=https\\:\/\/services\.gradle\.org\/distributions\/gradle-[\d.]+-(all|bin)\.zip$/m);
  assert.match(wrapper, /^validateDistributionUrl=true$/m);
  // Published by Gradle beside gradle-8.11.1-all.zip. Change it together with the URL.
  assert.match(wrapper, /gradle-8\.11\.1-all\.zip$/m);
  assert.match(wrapper, /^distributionSha256Sum=89d4e70e4e84e2d2dfbb63e4daa53e21b25017cc70c37e4eea31ee51fb15098a$/m);
});
