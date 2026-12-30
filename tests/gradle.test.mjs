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

test("the Gradle wrapper downloads only from services.gradle.org with validation on", () => {
  const wrapper = read("android/gradle/wrapper/gradle-wrapper.properties");
  assert.match(wrapper, /^distributionUrl=https\\:\/\/services\.gradle\.org\/distributions\/gradle-[\d.]+-(all|bin)\.zip$/m);
  assert.match(wrapper, /^validateDistributionUrl=true$/m);
});
