import assert from "node:assert/strict";
import { test } from "node:test";
import { checkApk, parseBadging, parseIntentFilters } from "../scripts/verify-apk.mjs";

const badging = `package: name='com.zerosum.raptcards' versionCode='7' versionName='0.1.0' platformBuildVersionName='16' platformBuildVersionCode='36' compileSdkVersion='36' compileSdkVersionCodename='16'
sdkVersion:'23'
targetSdkVersion:'36'
uses-permission: name='android.permission.INTERNET'
uses-permission: name='android.permission.CAMERA'
uses-permission: name='android.permission.VIBRATE'
application-label:'Rapt cARds'
application-debuggable
feature-group: label=''
  uses-feature-not-required: name='android.hardware.camera'
  uses-feature-not-required: name='android.hardware.camera.ar'
  uses-feature: name='android.hardware.faketouch'
`;

const xmltree = `N: android=http://schemas.android.com/apk/res/android (line=2)
  E: manifest (line=2)
    A: package="com.zerosum.raptcards" (Raw: "com.zerosum.raptcards")
      E: application (line=20)
        E: activity (line=32)
          A: http://schemas.android.com/apk/res/android:name(0x01010003)="com.zerosum.raptcards.MainActivity" (Raw: "com.zerosum.raptcards.MainActivity")
            E: intent-filter (line=40)
              E: action (line=41)
                A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.intent.action.MAIN" (Raw: "android.intent.action.MAIN")
              E: category (line=42)
                A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.intent.category.LAUNCHER" (Raw: "android.intent.category.LAUNCHER")
            E: intent-filter (line=47)
              A: http://schemas.android.com/apk/res/android:autoVerify(0x010104ee)=true
              E: action (line=48)
                A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.intent.action.VIEW" (Raw: "android.intent.action.VIEW")
              E: category (line=49)
                A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.intent.category.DEFAULT" (Raw: "android.intent.category.DEFAULT")
              E: category (line=50)
                A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.intent.category.BROWSABLE" (Raw: "android.intent.category.BROWSABLE")
              E: data (line=51)
                A: http://schemas.android.com/apk/res/android:scheme(0x01010027)="https" (Raw: "https")
              E: data (line=52)
                A: http://schemas.android.com/apk/res/android:host(0x01010028)="raptcards.com" (Raw: "raptcards.com")
              E: data (line=53)
                A: http://schemas.android.com/apk/res/android:pathPrefix(0x0101002b)="/c/" (Raw: "/c/")
              E: data (line=54)
                A: http://schemas.android.com/apk/res/android:pathPrefix(0x0101002b)="/e/" (Raw: "/e/")
              E: data (line=55)
                A: http://schemas.android.com/apk/res/android:path(0x0101002a)="/order-status" (Raw: "/order-status")
              E: data (line=56)
                A: http://schemas.android.com/apk/res/android:path(0x0101002a)="/order-status/" (Raw: "/order-status/")
        E: provider (line=60)
          A: http://schemas.android.com/apk/res/android:name(0x01010003)="androidx.core.content.FileProvider" (Raw: "androidx.core.content.FileProvider")
`;

test("parses aapt2 badging", () => {
  const b = parseBadging(badging);
  assert.equal(b.packageName, "com.zerosum.raptcards");
  assert.equal(b.versionCode, "7");
  assert.equal(b.versionName, "0.1.0");
  assert.equal(b.minSdk, 23);
  assert.equal(b.targetSdk, 36);
  assert.deepEqual(b.permissions, ["android.permission.INTERNET", "android.permission.CAMERA", "android.permission.VIBRATE"]);
  assert.deepEqual(b.requiredFeatures, ["android.hardware.faketouch"]);
  assert.equal(b.debuggable, true);
});

test("parses intent filters from the aapt2 xmltree", () => {
  const filters = parseIntentFilters(xmltree);
  assert.equal(filters.length, 2);
  assert.equal(filters[0].autoVerify, false);
  assert.deepEqual(filters[1], {
    autoVerify: true,
    actions: ["android.intent.action.VIEW"],
    categories: ["android.intent.category.DEFAULT", "android.intent.category.BROWSABLE"],
    schemes: ["https"],
    hosts: ["raptcards.com"],
    pathPrefixes: ["/c/", "/e/"],
    paths: ["/order-status", "/order-status/"],
    otherPaths: [],
  });
});

test("a conforming APK passes", () => {
  assert.deepEqual(checkApk(parseBadging(badging), parseIntentFilters(xmltree)), []);
});

test("contract violations are reported", () => {
  /** @param {string} b @param {string} x @param {RegExp} expected @param {{release?: boolean}} [options] */
  const fails = (b, x, expected, options) => {
    const problems = checkApk(parseBadging(b), parseIntentFilters(x), options);
    assert.ok(problems.some((p) => expected.test(p)), `expected ${expected} in ${JSON.stringify(problems)}`);
  };
  fails(badging.replace("targetSdkVersion:'36'", "targetSdkVersion:'35'"), xmltree, /targetSdk is 35/);
  fails(badging.replace("com.zerosum.raptcards", "com.example.app"), xmltree, /package is/);
  fails(badging.replace("uses-permission: name='android.permission.CAMERA'\n", ""), xmltree, /missing permission android\.permission\.CAMERA/);
  fails(`${badging}uses-permission: name='android.permission.RECORD_AUDIO'\n`, xmltree, /forbidden permission/);
  fails(`${badging}  uses-feature: name='android.hardware.camera'\n`, xmltree, /must be optional/);
  fails(badging, xmltree, /debuggable/, { release: true });
  fails(badging, xmltree.replace(/^.*autoVerify.*\n/m, ""), /not autoVerify/);
  fails(badging, xmltree.replace('"raptcards.com" (Raw: "raptcards.com")', '"evil.example" (Raw: "evil.example")'), /hosts/);
  fails(badging, xmltree.replace('"/e/" (Raw: "/e/")', '"/" (Raw: "/")'), /path prefixes/);
  fails(badging, xmltree.replace('"/order-status" (Raw: "/order-status")', '"/account" (Raw: "/account")'), /App Links paths are/);
  fails(badging, xmltree.replace(/^.*android:path\(.*"\/order-status\/".*\n/m, ""), /App Links paths are/);
  // A prefix would also claim /order-status-anything.
  fails(badging, xmltree.replace('android:path(0x0101002a)="/order-status"', 'android:pathPrefix(0x0101002b)="/order-status"'), /path prefixes/);
  fails(badging, xmltree.replace('android:path(0x0101002a)="/order-status"', 'android:pathPattern(0x0101002c)="/order-status"'), /unexpected path rules/);
  fails(badging, xmltree.replace('"https" (Raw: "https")', '"http" (Raw: "http")'), /schemes/);
  fails(badging, xmltree.replace(/android\.intent\.action\.VIEW/g, "android.intent.action.SEND"), /exactly one VIEW/);
});
