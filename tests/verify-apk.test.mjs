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
    unexpected: [],
  });
});

test("a conforming APK passes", () => {
  assert.deepEqual(checkApk(parseBadging(badging), parseIntentFilters(xmltree)), []);
});

test("any other matching rule on the App Links filter is reported", () => {
  /** @param {string} block Lines added at the end of the App Links filter. */
  const withRule = (block) => checkApk(parseBadging(badging), parseIntentFilters(xmltree.replace("\n        E: provider", `\n${block}\n        E: provider`)));
  /** @param {string} name @param {string} value */
  const data = (name, value) => `              E: data (line=57)\n                A: http://schemas.android.com/apk/res/android:${name}(0x010103a5)="${value}" (Raw: "${value}")`;
  // Scheme-specific-part rules match on their own, beside every host and path rule.
  for (const [name, value] of [["sspPrefix", "//raptcards.com/some-page"], ["ssp", "//raptcards.com/x"], ["sspPattern", ".*"], ["port", "8443"], ["mimeType", "text/plain"], ["query", "a=b"], ["fragmentPrefix", "x"]]) {
    const problems = withRule(data(name, value));
    assert.ok(problems.some((p) => p.includes(`unexpected matching rules: ${name}=${value}`)), `${name}: ${JSON.stringify(problems)}`);
  }
  const group = withRule("              E: uri-relative-filter-group (line=57)");
  assert.ok(group.some((p) => /uri-relative-filter-group/.test(p)), JSON.stringify(group));
  const action = withRule('              E: action (line=57)\n                A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.intent.action.SEND" (Raw: "android.intent.action.SEND")');
  assert.ok(action.some((p) => /App Links actions are/.test(p)), JSON.stringify(action));
  const category = withRule('              E: category (line=57)\n                A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.intent.category.APP_BROWSER" (Raw: "android.intent.category.APP_BROWSER")');
  assert.ok(category.some((p) => /App Links categories are/.test(p)), JSON.stringify(category));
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
  // Named one by one, so that dropping any of them from the script fails here.
  for (const permission of [
    ...["RECORD_AUDIO", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "READ_CONTACTS", "WRITE_CONTACTS"],
    ...["READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_PHONE_STATE", "READ_SMS"],
    ...["SYSTEM_ALERT_WINDOW", "REQUEST_INSTALL_PACKAGES", "QUERY_ALL_PACKAGES"],
  ].map((name) => `android.permission.${name}`).concat("com.google.android.gms.permission.AD_ID")) {
    fails(`${badging}uses-permission: name='${permission}'\n`, xmltree, new RegExp(`forbidden permission ${permission.replaceAll(".", "\\.")}$`));
  }
  fails(`${badging}  uses-feature: name='android.hardware.camera'\n`, xmltree, /must be optional/);
  fails(badging, xmltree, /debuggable/, { release: true });
  fails(badging, xmltree.replace(/^.*autoVerify.*\n/m, ""), /not autoVerify/);
  fails(badging, xmltree.replace('"raptcards.com" (Raw: "raptcards.com")', '"evil.example" (Raw: "evil.example")'), /hosts/);
  fails(badging, xmltree.replace('"/e/" (Raw: "/e/")', '"/" (Raw: "/")'), /path prefixes/);
  fails(badging, xmltree.replace('"/order-status" (Raw: "/order-status")', '"/account" (Raw: "/account")'), /App Links paths are/);
  fails(badging, xmltree.replace(/^.*android:path\(.*"\/order-status\/".*\n/m, ""), /App Links paths are/);
  // A prefix would also claim /order-status-anything.
  fails(badging, xmltree.replace('android:path(0x0101002a)="/order-status"', 'android:pathPrefix(0x0101002b)="/order-status"'), /path prefixes/);
  fails(badging, xmltree.replace('android:path(0x0101002a)="/order-status"', 'android:pathPattern(0x0101002c)="/order-status"'), /unexpected matching rules/);
  fails(badging, xmltree.replace('"https" (Raw: "https")', '"http" (Raw: "http")'), /schemes/);
  fails(badging, xmltree.replace(/android\.intent\.action\.VIEW/g, "android.intent.action.SEND"), /exactly one VIEW/);
});
