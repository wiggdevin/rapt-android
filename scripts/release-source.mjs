#!/usr/bin/env node
// Decides whether this workflow run may release, before any job that can see a secret starts.
// Prints the one commit to build, and gives it to the signing job as the `commit` output.
//
// A release is a manual run on main and nothing else. An older commit carries its own copy of the
// workflow and of this script, so the play-release environment must refuse every other ref as well
// (docs/RELEASE.md, section 3).
//
// Needs a full clone with origin/main. Reads GITHUB_EVENT_NAME, GITHUB_REF and GITHUB_SHA.
import { execFileSync, spawnSync } from "node:child_process";
import { appendFileSync } from "node:fs";
import { OFFSET_FILE, parseOffset } from "./version-code.mjs";

const MAIN = "refs/remotes/origin/main";

/** @param {string[]} args */
const git = (...args) => execFileSync("git", args, { encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] }).trim();

/**
 * The contents of a file in git, byte for byte.
 * @param {string} object A blob id, or commit:path.
 */
const blob = (object) => execFileSync("git", ["cat-file", "blob", object], { encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] });

/** The highest version code offset that any commit in main's history has carried. */
function highestOffsetOnMain() {
  // Also a raise made on a side branch and taken back before the merge, or made in a merge commit
  // itself. --diff-merges=separate, not -m, so that the runner's git settings cannot turn that off.
  const changes = git("log", "--full-history", "--diff-merges=separate", "--no-renames", "--raw", "--no-abbrev", "--format=", MAIN, "--", `:/${OFFSET_FILE}`);
  const ids = changes.split("\n").map((line) => line.split(/\s+/)[3]).filter((id) => id && !/^0+$/.test(id));
  let highest = 0;
  for (const id of new Set(ids)) {
    const text = blob(id);
    try {
      highest = Math.max(highest, parseOffset(text));
    } catch {
      // No release can have used an offset that is not a number: both checks refuse it.
    }
  }
  return highest;
}

/**
 * Refuses a commit whose versionCode could repeat or fall below one that an earlier release had.
 * @param {string} commit
 */
function checkVersionCodeOrder(commit) {
  let text;
  try {
    text = blob(`${commit}:${OFFSET_FILE}`);
  } catch {
    throw new Error(`commit ${commit} has no ${OFFSET_FILE}, so its versionCode cannot be ordered`);
  }
  const offset = parseOffset(text);
  const highest = highestOffsetOnMain();
  if (offset < highest) {
    throw new Error(`commit ${commit} has version code offset ${offset}, but main has had ${highest}: its versionCode could repeat or go down. Release a commit on main with offset ${highest} or higher`);
  }
}

/** @param {NodeJS.ProcessEnv} env */
function releaseCommit(env) {
  const { GITHUB_EVENT_NAME: event, GITHUB_REF: ref = "", GITHUB_SHA: sha = "" } = env;
  if (!/^[0-9a-f]{40}$/.test(sha)) throw new Error("GITHUB_SHA is not a commit id");

  if (!(event === "workflow_dispatch" && ref === "refs/heads/main")) {
    throw new Error(`a release starts only from a manual run on main, not from ${event} on "${ref}"`);
  }

  if (git("rev-parse", "--is-shallow-repository") !== "false") throw new Error("the clone is shallow, so main's history cannot be checked");
  // Refuses an id that is no commit in this clone.
  const commit = git("rev-parse", "--verify", `${sha}^{commit}`);
  // Exit code 1 means "not an ancestor"; anything else but 0 means main itself could not be read.
  const { status } = spawnSync("git", ["merge-base", "--is-ancestor", commit, MAIN]);
  if (status === 1) throw new Error(`commit ${commit} is not in the history of main. Merge it through a reviewed pull request first`);
  if (status !== 0) throw new Error("origin/main could not be read, so its history cannot be checked");

  checkVersionCodeOrder(commit);
  return commit;
}

try {
  const commit = releaseCommit(process.env);
  if (process.env.GITHUB_OUTPUT) appendFileSync(process.env.GITHUB_OUTPUT, `commit=${commit}\n`);
  console.log(`Releasing ${commit}`);
} catch (error) {
  console.error(`::error::${error instanceof Error ? error.message : error} (docs/RELEASE.md)`);
  process.exitCode = 1;
}
