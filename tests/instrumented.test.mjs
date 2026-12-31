import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";
import { checkCases, parseCases } from "../scripts/check-instrumented.mjs";
import { root } from "./helpers.mjs";

const testCase = (/** @type {string} */ suite, /** @type {string} */ name, body = "") =>
  `  <testcase name="${name}" classname="com.zerosum.raptcards.${suite}" time="1.5"${body ? `>\n    ${body}\n  </testcase>` : " />"}`;
const report = (/** @type {string[]} */ ...cases) =>
  `<?xml version='1.0' encoding='UTF-8' ?>\n<testsuite name="x" tests="${cases.length}">\n${cases.join("\n")}\n</testsuite>\n`;
const check = (/** @type {string} */ xml, skips = ["ATest#waits"]) => checkCases(parseCases(xml), ["ATest", "BTest"], skips);

test("a run passes when every named class ran and only the named case was skipped", () => {
  const xml = report(testCase("ATest", "one"), testCase("ATest", "waits", "<skipped />"), testCase("BTest", "two"));
  assert.deepEqual(check(xml), []);
});

test("a run fails when a class ran nothing, a case was skipped unasked or a case failed", () => {
  assert.deepEqual(check(report()), ["ATest ran no test", "BTest ran no test"]);
  assert.deepEqual(check(report(testCase("ATest", "waits", "<skipped />"), testCase("BTest", "two"))), ["ATest ran no test"]);
  assert.deepEqual(check(report(testCase("ATest", "one"), testCase("BTest", "two", "<skipped/>"))), ["BTest#two was skipped", "BTest ran no test"]);
  for (const body of ['<failure message="no">trace</failure>', "<error>trace</error>"]) {
    const xml = report(testCase("ATest", "one"), testCase("BTest", "two"), testCase("BTest", "three", body));
    assert.deepEqual(check(xml), ["BTest#three failed"]);
  }
  assert.deepEqual(checkCases(parseCases(report(testCase("ATest", "one"))), [], []), ["no test class was named"]);
});

test("a run fails when a required case is missing or did not pass", () => {
  const run = (/** @type {string[]} */ ...cases) => checkCases(parseCases(report(...cases)), ["ATest"], [], ["ATest#one", "ATest#two"]);
  assert.deepEqual(run(testCase("ATest", "one"), testCase("ATest", "two")), []);
  assert.deepEqual(run(testCase("ATest", "one")), ["ATest#two did not pass"]);
  assert.deepEqual(run(testCase("ATest", "one"), testCase("ATest", "two", "<skipped />")), ["ATest#two was skipped", "ATest#two did not pass"]);
});

test("the command fails the job without a report, and reads reports in subfolders", () => {
  const dir = mkdtempSync(join(tmpdir(), "reports-"));
  const run = (/** @type {string[]} */ ...options) =>
    spawnSync(process.execPath, ["scripts/check-instrumented.mjs", dir, ...options, "ATest"], { cwd: root, encoding: "utf8" });
  try {
    assert.equal(run().status, 1);
    mkdirSync(join(dir, "connected", "debug"), { recursive: true });
    writeFileSync(join(dir, "connected", "debug", "TEST-device.xml"), report(testCase("ATest", "one")));
    const passed = run();
    assert.equal(passed.status, 0, passed.stderr);
    assert.match(passed.stdout, /^ATest: 1 passed, 0 skipped, 0 failed$/m);
    assert.equal(run("--require", "ATest#one").status, 0);
    assert.match(run("--require", "ATest#gone").stderr, /^FAIL: ATest#gone did not pass$/m);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});
