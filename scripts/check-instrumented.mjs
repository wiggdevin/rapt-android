#!/usr/bin/env node
// Gradle succeeds when a connected run has no test and when every test was skipped. This reads the
// run's XML reports and fails unless each named class ran a test that passed, each case named with
// --require passed, no case failed and no case was skipped but the ones named with --skip.
//
//   node scripts/check-instrumented.mjs <reports dir> [--skip Class#method]... [--require Class#method]... Class...
import { existsSync, readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";
import { pathToFileURL } from "node:url";

const PACKAGE = "com.zerosum.raptcards.";

/** @param {string} xml One JUnit report. */
export function parseCases(xml) {
  return [...xml.matchAll(/<testcase\b([^>]*?)(?:\/>|>([\s\S]*?)<\/testcase>)/g)].map(([, tag, body = ""]) => {
    const attribute = (/** @type {string} */ name) => tag.match(new RegExp(`\\s${name}="([^"]*)"`))?.[1] ?? "";
    const outcome = /<(failure|error)\b/.test(body) ? "failed" : /<skipped\b/.test(body) ? "skipped" : "passed";
    return { suite: attribute("classname").replace(PACKAGE, ""), name: attribute("name"), outcome };
  });
}

/**
 * @param {ReturnType<typeof parseCases>} cases
 * @param {string[]} suites Classes that must each have a case that passed.
 * @param {string[]} skips Cases that may be skipped, as Class#method.
 * @param {string[]} [required] Cases that must each have run and passed, as Class#method.
 */
export function checkCases(cases, suites, skips, required = []) {
  const problems = cases
    .filter((c) => c.outcome === "failed" || (c.outcome === "skipped" && !skips.includes(`${c.suite}#${c.name}`)))
    .map((c) => `${c.suite}#${c.name} ${c.outcome === "failed" ? "failed" : "was skipped"}`);
  for (const suite of suites) {
    if (!cases.some((c) => c.suite === suite && c.outcome === "passed")) problems.push(`${suite} ran no test`);
  }
  for (const test of required) {
    if (!cases.some((c) => `${c.suite}#${c.name}` === test && c.outcome === "passed")) problems.push(`${test} did not pass`);
  }
  if (suites.length === 0) problems.push("no test class was named");
  return problems;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [dir = "", ...rest] = process.argv.slice(2);
  /** @type {string[]} */
  const suites = [];
  /** @type {string[]} */
  const skips = [];
  /** @type {string[]} */
  const required = [];
  for (let i = 0; i < rest.length; i++) {
    if (rest[i] === "--skip") skips.push(rest[++i] ?? "");
    else if (rest[i] === "--require") required.push(rest[++i] ?? "");
    else suites.push(rest[i]);
  }
  const reports = existsSync(dir) ? readdirSync(dir, { recursive: true, encoding: "utf8" }).filter((f) => f.endsWith(".xml")) : [];
  const cases = reports.flatMap((f) => parseCases(readFileSync(join(dir, f), "utf8")));
  for (const suite of suites) {
    const count = (/** @type {string} */ outcome) => cases.filter((c) => c.suite === suite && c.outcome === outcome).length;
    console.log(`${suite}: ${count("passed")} passed, ${count("skipped")} skipped, ${count("failed")} failed`);
  }
  const problems = checkCases(cases, suites, skips, required);
  for (const p of problems) console.error(`FAIL: ${p}`);
  if (problems.length > 0) process.exit(1);
  console.log("Instrumented tests OK");
}
