import assert from "node:assert/strict";
import { test } from "node:test";
import { read, trackedFiles } from "./helpers.mjs";

const tracked = trackedFiles();

test("no signing or credential files are tracked", () => {
  const banned = /\.(jks|keystore|p12|pfx|pem|key|aab|apk)$|(^|\/)(keystore\.properties|google-services\.json|local\.properties|\.env(\..*)?)$|service-account.*\.json$/i;
  assert.deepEqual(tracked.filter((f) => banned.test(f) && !f.endsWith(".env.example")), []);
});

test(".gitignore blocks keystores and Play credentials", () => {
  const ignore = read(".gitignore");
  for (const rule of ["*.jks", "*.keystore", "keystore.properties", "google-services.json", "*service-account*.json"]) {
    assert.ok(ignore.split("\n").includes(rule), `.gitignore lacks ${rule}`);
  }
});

test("every workflow pins actions to a commit and keeps the token read-only", () => {
  const workflows = tracked.filter((f) => /^\.github\/workflows\/.*\.ya?ml$/.test(f));
  for (const expected of ["ci.yml", "android-release.yml", "secret-scan.yml"]) assert.ok(workflows.includes(`.github/workflows/${expected}`), `missing ${expected}`);
  for (const file of workflows) {
    const yml = read(file);
    assert.match(yml, /^permissions:\n  contents: read$/m, `${file} must default to a read-only token`);
    assert.doesNotMatch(yml, /:\s*write\b/, `${file} must not grant a write scope`);
    const uses = [...yml.matchAll(/uses:\s*(\S+)/g)].map((m) => m[1]);
    assert.ok(uses.length > 0, `${file} uses no actions?`);
    for (const use of uses) assert.match(use, /@[0-9a-f]{40}$/, `${file}: ${use} is not pinned to a commit SHA`);
    assert.doesNotMatch(yml, /pull_request_target/, `${file} must not run with secrets on fork pull requests`);
    assert.doesNotMatch(yml, /npm (ci|install)(?! --ignore-scripts)/, `${file} must install with --ignore-scripts`);
  }
});

test("CI runs the full gate and never touches secrets", () => {
  const ci = read(".github/workflows/ci.yml");
  for (const step of ["npm run typecheck", "npm test", "npm run build", "testDebugUnitTest", ":app:connectedDebugAndroidTest", "api-level: 29", "raptOldWebView=required", "lintDebug", "assembleDebug", "assembleRelease", "bundleRelease", "scripts/verify-apk.mjs --release"]) {
    assert.ok(ci.includes(step), `ci.yml lacks ${step}`);
  }
  assert.doesNotMatch(ci, /secrets\./);
  assert.doesNotMatch(ci, /^\s*environment:/m);
});

test("CI checks that every instrumented test class ran", () => {
  const ci = read(".github/workflows/ci.yml");
  const commands = ci.match(/^ +node scripts\/check-instrumented\.mjs (?:.*\\\n)*.*$/gm) ?? [];
  const named = commands.flatMap((command) => command.split(/[\s\\]+/).filter((word) => /^\w+Test$/.test(word)));
  const classes = tracked.filter((f) => /^android\/app\/src\/androidTest\/.*Test\.java$/.test(f)).map((f) => f.replace(/^.*\/|\.java$/g, ""));
  assert.ok(classes.length > 0, "no instrumented test classes found");
  assert.deepEqual([...new Set(named)].sort(), classes.sort());
});

// The Android 14 job holds some of the same commands, so only this job's own lines count here.
test("the Android 10 job runs the old WebView tests and proves that each one passed", () => {
  const job = read(".github/workflows/ci.yml").match(/^  old-webview:\n(?:(?: {4}.*)?\n)*/m)?.[0] ?? "";
  assert.match(job, /^ +api-level: 29$/m);
  assert.match(job, /:app:connectedDebugAndroidTest -Pandroid\.testInstrumentationRunnerArguments\.class=com\.zerosum\.raptcards\.OldWebViewTest -Pandroid\.testInstrumentationRunnerArguments\.raptOldWebView=required /);

  const source = read("android/app/src/androidTest/java/com/zerosum/raptcards/OldWebViewTest.java");
  const methods = [...source.matchAll(/@Test\s+public void (\w+)\(/g)].map((m) => m[1]);
  assert.ok(methods.length >= 3, `found only ${methods.length} old WebView tests`);
  // Every line of the step's script, so nothing before or after the command can forgive its failure.
  const script = job.match(/^ {6}- name: All three old WebView tests ran and passed\n {8}run: \|\n((?: {8}.*\n)*)/m)?.[1] ?? "";
  assert.deepEqual(script.split(/[\s\\]+/).filter(Boolean), [
    "node",
    "scripts/check-instrumented.mjs",
    "android/app/build/outputs/androidTest-results",
    ...methods.flatMap((method) => ["--require", `OldWebViewTest#${method}`]),
    "OldWebViewTest",
  ]);
  // No step may be skipped or forgiven from outside its script. The report upload runs always().
  assert.doesNotMatch(job, /continue-on-error|^ +(?:- )?if: (?!always\(\)$)/m);
});

test("the release workflow signs only inside the protected environment", () => {
  const release = read(".github/workflows/android-release.yml");
  assert.match(release, /^    environment: play-release$/m);
  assert.doesNotMatch(release, /^\s*pull_request:/m);
  assert.match(release, /workflow_dispatch:/);
  assert.match(release, /default: draft/);
  // The keystore goes even when the build or the signature check fails.
  assert.match(release, /- name: Remove the keystore\n\s+if: always\(\)\n\s+run: rm -f "\$\{RUNNER_TEMP\}\/upload\.jks"\n/);
  assert.match(release, /jarsigner -verify/);
  assert.match(release, /scripts\/verify-apk\.mjs --release/);
  // A re-run would reuse the run number, and so the versionCode.
  assert.match(release, /if: \$\{\{ github\.run_attempt > 1 \}\}\n\s+run: \|\n(?:.*\n){1,2}\s+exit 1/);
  // Secrets reach steps through env or `with`, never interpolated into a shell script.
  for (const block of release.matchAll(/run: \|\n((?:\s{10,}.*\n?)+)/g)) assert.doesNotMatch(block[1], /\$\{\{\s*secrets\./);
  assert.doesNotMatch(release, /run: .*\$\{\{\s*secrets\./);
});

// Behaviour is covered by the JVM tests in android/app/src/test, AndroidWiringTest included. These
// guard what a passing run cannot show: that nothing new becomes callable, parsed or logged.
test("native code exposes nothing to JavaScript, parses no page intent and logs no link", () => {
  const sources = tracked.filter((f) => /^android\/app\/src\/main\/java\/.*\.java$/.test(f));
  assert.ok(sources.length >= 12, `found only ${sources.length} sources`);
  for (const file of sources) {
    const code = read(file).replace(/\/\*[\s\S]*?\*\/|^\s*\/\/.*$/gm, "");
    assert.doesNotMatch(code, /@PluginMethod|@JavascriptInterface|addJavascriptInterface/, `${file} is callable from the page`);
    assert.doesNotMatch(code, /Intent\.parseUri|putExtra/, `${file} copies data into an intent`);
    assert.doesNotMatch(code, /\bLog(ger)?\.|System\.(out|err)/, `${file} logs`);
  }
});

test("Capacitor's two always-on JavaScript interfaces are removed, under the names it uses", () => {
  const plugin = read("android/app/src/main/java/com/zerosum/raptcards/RaptShellPlugin.java");
  assert.match(plugin, /webView\.removeJavascriptInterface\(name\)/);
  const dir = "node_modules/@capacitor/android/capacitor/src/main/java/com/getcapacitor/plugin";
  for (const source of ["CapacitorCookies", "CapacitorHttp"]) {
    const names = [...read(`${dir}/${source}.java`).matchAll(/addJavascriptInterface\(this, "([^"]+)"\)/g)].map((m) => m[1]);
    assert.equal(names.length, 1, `${source} changed how it registers`);
    assert.ok(plugin.includes(`"${names[0]}"`), `${names[0]} is not removed`);
  }
});

// A source check of the method that registers the built-ins. That the app holds no other plugin,
// wherever one might be added, is checked on a real bridge in AndroidWiringTest.
test("each plugin registerAllPlugins() names has an empty stand-in of the same name", () => {
  const bridge = read("node_modules/@capacitor/android/capacitor/src/main/java/com/getcapacitor/Bridge.java");
  const registration = bridge.match(/private void registerAllPlugins\(\) \{\n([\s\S]*?)\n    \}\n/)?.[1];
  assert.ok(registration, "Capacitor changed how it registers plugins");
  const builtIn = [...registration.matchAll(/registerPlugin\(com\.getcapacitor\.plugin\.(\w+)\.class\)/g)].map((m) => m[1]).sort();
  assert.deepEqual(builtIn, ["CapacitorCookies", "CapacitorHttp", "WebView"]);
  // Besides those there are only the two loops over the app's own plugins, so a new one in another
  // spelling is noticed too.
  assert.equal(registration.match(/registerPlugin\w*\(/g)?.length, builtIn.length + 2);

  const code = (/** @type {string} */ path) => read(path).replace(/\/\*[\s\S]*?\*\/|^\s*\/\/.*$/gm, "");
  const stands = code("android/app/src/main/java/com/zerosum/raptcards/EmptyPlugins.java");
  const main = code("android/app/src/main/java/com/zerosum/raptcards/MainActivity.java");
  for (const name of builtIn) {
    const stand = stands.match(new RegExp(`@CapacitorPlugin\\(name = "${name}"\\)\\s+public static class (\\w+) extends Plugin \\{\\}`))?.[1];
    assert.ok(stand, `${name} has no empty stand-in`);
    // A statement of its own line, which a commented-out one is not.
    assert.match(main, new RegExp(`^\\s*registerPlugin\\(EmptyPlugins\\.${stand}\\.class\\);$`, "m"), `${stand} is not registered`);
  }
});
