#!/usr/bin/env node
// Decides whether this workflow run may release, before any job that can see a secret starts.
// Prints the one commit to build, and gives it to the signing job as the `commit` output.
//
// Needs a full clone with origin/main. Reads GITHUB_EVENT_NAME, GITHUB_REF and GITHUB_SHA.
import { execFileSync, spawnSync } from "node:child_process";
import { appendFileSync } from "node:fs";

const MAIN = "refs/remotes/origin/main";

/** @param {string[]} args */
const git = (...args) => execFileSync("git", args, { encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] }).trim();

/** @param {NodeJS.ProcessEnv} env */
function releaseCommit(env) {
  const { GITHUB_EVENT_NAME: event, GITHUB_REF: ref = "", GITHUB_SHA: sha = "" } = env;
  if (!/^[0-9a-f]{40}$/.test(sha)) throw new Error("GITHUB_SHA is not a commit id");

  const tag = event === "push" && ref.startsWith("refs/tags/") ? ref.slice("refs/tags/".length) : null;
  if (tag === null && !(event === "workflow_dispatch" && ref === "refs/heads/main")) {
    throw new Error(`a release starts from a version tag or from a manual run on main, not from ${event} on "${ref}"`);
  }

  if (git("rev-parse", "--is-shallow-repository") !== "false") throw new Error("the clone is shallow, so main's history cannot be checked");
  // An annotated tag is an object of its own: resolve it to the commit it names.
  const commit = git("rev-parse", "--verify", `${sha}^{commit}`);
  // Exit code 1 means "not an ancestor"; anything else but 0 means main itself could not be read.
  const { status } = spawnSync("git", ["merge-base", "--is-ancestor", commit, MAIN]);
  if (status === 1) throw new Error(`commit ${commit} is not in the history of main. Merge it through a reviewed pull request first`);
  if (status !== 0) throw new Error("origin/main could not be read, so its history cannot be checked");

  if (tag !== null) {
    const { version } = JSON.parse(git("show", `${commit}:package.json`));
    if (tag !== `v${version}`) throw new Error(`tag ${tag} does not match package.json version ${version}`);
  }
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
