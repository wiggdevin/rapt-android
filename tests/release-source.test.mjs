import assert from "node:assert/strict";
import { execFileSync, spawnSync } from "node:child_process";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { after, before, test } from "node:test";
import { read, root } from "./helpers.mjs";
import { OFFSET_FILE } from "../scripts/version-code.mjs";

// A throwaway remote and a clone of it. Nothing here touches this repository.
let dir = "";
let clone = "";
let merged = "";
let unmerged = "";

const env = { PATH: process.env.PATH, HOME: tmpdir(), GIT_CONFIG_GLOBAL: "/dev/null", GIT_CONFIG_NOSYSTEM: "1" };

/** @param {string[]} args */
const git = (...args) =>
  execFileSync("git", ["-c", "user.name=Test", "-c", "user.email=test@example.com", ...args], { cwd: clone, env, encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] }).trim();

/** @param {string} version */
function commitVersion(version) {
  writeFileSync(join(clone, "package.json"), JSON.stringify({ version }));
  git("add", "package.json");
  git("commit", "-q", "-m", version);
  return git("rev-parse", "HEAD");
}

before(() => {
  dir = mkdtempSync(join(tmpdir(), "release-source-"));
  clone = join(dir, "clone");
  execFileSync("git", ["init", "-q", "--bare", "-b", "main", join(dir, "origin.git")], { env });
  execFileSync("git", ["init", "-q", "-b", "main", clone], { env });
  git("remote", "add", "origin", join(dir, "origin.git"));
  mkdirSync(join(clone, "android"));
  writeFileSync(join(clone, OFFSET_FILE), "0\n");
  git("add", OFFSET_FILE);
  merged = commitVersion("1.2.3");
  commitVersion("1.2.4");
  git("push", "-q", "origin", "main");
  git("checkout", "-q", "-b", "feature");
  unmerged = commitVersion("1.3.0");
});

after(() => rmSync(dir, { recursive: true, force: true }));

/**
 * @param {string} event
 * @param {string} ref
 * @param {string} sha
 * @param {string} [cwd]
 */
function run(event, ref, sha, cwd = clone) {
  const output = join(dir, "output");
  writeFileSync(output, "");
  const result = spawnSync(process.execPath, [`${root}scripts/release-source.mjs`], {
    cwd,
    encoding: "utf8",
    env: { ...env, GITHUB_EVENT_NAME: event, GITHUB_REF: ref, GITHUB_SHA: sha, GITHUB_OUTPUT: output },
  });
  return { status: result.status, stderr: result.stderr, output: readFileSync(output, "utf8") };
}

/**
 * @param {ReturnType<typeof run>} result
 * @param {RegExp} reason
 */
function assertRefused(result, reason) {
  assert.equal(result.status, 1);
  assert.match(result.stderr, reason);
  assert.equal(result.output, "", "a refused run must not name a commit to sign");
}

test("a merged commit with a matching tag is released, and only that commit", () => {
  assert.deepEqual(run("push", "refs/tags/v1.2.3", merged), { status: 0, stderr: "", output: `commit=${merged}\n` });
});

test("an annotated tag resolves to the commit it names", () => {
  git("tag", "-a", "v1.2.3", "-m", "release", merged);
  const tagObject = git("rev-parse", "v1.2.3");
  assert.notEqual(tagObject, merged);
  assert.equal(run("push", "refs/tags/v1.2.3", tagObject).output, `commit=${merged}\n`);
});

test("a manual run on main is released", () => {
  assert.equal(run("workflow_dispatch", "refs/heads/main", merged).status, 0);
});

test("an unmerged commit is refused even when its tag matches its version", () => {
  assertRefused(run("push", "refs/tags/v1.3.0", unmerged), /not in the history of main/);
});

test("an unmerged commit is refused on a run that claims to be main", () => {
  assertRefused(run("workflow_dispatch", "refs/heads/main", unmerged), /not in the history of main/);
});

test("a manual run from any other ref is refused, merged or not", () => {
  for (const ref of ["refs/heads/feature", "refs/heads/not/main", "refs/tags/main", "refs/tags/v1.2.3", ""]) {
    for (const sha of [merged, unmerged]) assertRefused(run("workflow_dispatch", ref, sha), /manual run on main/);
  }
});

test("anything but a full commit id is refused, even when git could resolve it", () => {
  for (const sha of [merged.slice(0, 12), "main", "HEAD", ""]) {
    assertRefused(run("push", "refs/tags/v1.2.3", sha), /not a commit id/);
    assertRefused(run("workflow_dispatch", "refs/heads/main", sha), /not a commit id/);
  }
});

test("other events are refused", () => {
  assertRefused(run("push", "refs/heads/main", merged), /manual run on main/);
  assertRefused(run("pull_request", "refs/tags/v1.2.3", merged), /manual run on main/);
});

test("a tag that does not match the version is refused", () => {
  for (const tag of ["v1.2.4", "1.2.3", "v1.2.3-rc"]) {
    assertRefused(run("push", `refs/tags/${tag}`, merged), /does not match package\.json version 1\.2\.3/);
  }
});

test("a clone that cannot prove the history is refused", () => {
  const shallow = join(dir, "shallow");
  execFileSync("git", ["clone", "-q", "--depth", "1", "-b", "main", `file://${join(dir, "origin.git")}`, shallow], { env });
  const head = execFileSync("git", ["rev-parse", "HEAD"], { cwd: shallow, env, encoding: "utf8" }).trim();
  assertRefused(run("workflow_dispatch", "refs/heads/main", head, shallow), /shallow/);

  const noMain = join(dir, "no-main");
  execFileSync("git", ["clone", "-q", clone, noMain], { env });
  execFileSync("git", ["update-ref", "-d", "refs/remotes/origin/main"], { cwd: noMain, env });
  assertRefused(run("workflow_dispatch", "refs/heads/main", merged, noMain), /origin\/main/);
});

/**
 * A repository of its own, for the history of the version code offset.
 * @param {string} name
 */
function offsetHistory(name) {
  const repo = join(dir, name);
  execFileSync("git", ["init", "-q", "-b", "main", repo], { env });
  /** @param {string[]} args */
  const g = (...args) =>
    execFileSync("git", ["-c", "user.name=Test", "-c", "user.email=test@example.com", ...args], { cwd: repo, env, encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] }).trim();
  let count = 0;
  /** @param {string | null} offset Contents of the offset file, or null to remove it. */
  const commit = (offset) => {
    count += 1;
    writeFileSync(join(repo, "package.json"), JSON.stringify({ version: `1.0.${count}` }));
    mkdirSync(join(repo, "android"), { recursive: true });
    if (offset === null) rmSync(join(repo, OFFSET_FILE), { force: true });
    else writeFileSync(join(repo, OFFSET_FILE), offset);
    g("add", "-A");
    g("commit", "-q", "-m", `commit ${count}`);
    return g("rev-parse", "HEAD");
  };
  /**
   * A run with main as it is now and, as on a runner, the commit being released checked out.
   * @param {string} sha
   * @param {string} [event]
   * @param {string} [ref]
   */
  const release = (sha, event = "workflow_dispatch", ref = "refs/heads/main") => {
    g("update-ref", "refs/remotes/origin/main", "main");
    g("checkout", "-q", "--detach", sha);
    const result = run(event, ref, sha, repo);
    g("checkout", "-q", "main");
    return result;
  };
  return { repo, g, commit, release };
}

test("once the offset is raised, a commit from before the raise is refused", () => {
  const { commit, release, g } = offsetHistory("raised");
  const before = commit("0\n");
  const raised = commit("100\n");
  const later = commit("100\n");
  for (const sha of [raised, later]) assert.equal(release(sha).output, `commit=${sha}\n`);
  assertRefused(release(before), /offset 0, but main has had 100/);
  g("tag", "v1.0.1", before);
  assertRefused(release(before, "push", "refs/tags/v1.0.1"), /offset 0, but main has had 100/);
});

test("lowering the offset on main stops releases until it is back", () => {
  const { commit, release } = offsetHistory("lowered");
  commit("100\n");
  assertRefused(release(commit("99\n")), /offset 99, but main has had 100/);
  assertRefused(release(commit("0\n")), /offset 0, but main has had 100/);
  const restored = commit("100\n");
  assert.equal(release(restored).output, `commit=${restored}\n`);
});

test("a raise made and taken back on a merged side branch still counts", () => {
  // A commit on that branch is in main's history, so it can have been released with the raised offset.
  const { commit, release, g } = offsetHistory("side");
  commit("0\n");
  g("checkout", "-q", "-b", "side");
  const onSide = commit("500\n");
  commit("0\n");
  g("checkout", "-q", "main");
  g("merge", "-q", "--no-ff", "-m", "merge", "side");
  assertRefused(release(g("rev-parse", "HEAD")), /offset 0, but main has had 500/);
  assert.equal(release(onSide).output, `commit=${onSide}\n`);
});

test("a raise made only in a merge commit counts", () => {
  const { repo, commit, release, g } = offsetHistory("merge-only");
  commit("0\n");
  g("checkout", "-q", "-b", "side");
  commit("0\n");
  g("checkout", "-q", "main");
  g("merge", "-q", "--no-ff", "--no-commit", "side");
  writeFileSync(join(repo, OFFSET_FILE), "700\n");
  g("add", OFFSET_FILE);
  g("commit", "-q", "-m", "merge");
  const after = commit("0\n");
  assertRefused(release(after), /offset 0, but main has had 700/);
  // A git setting that hides what merge commits changed must not hide it from the check.
  g("config", "log.diffMerges", "off");
  assertRefused(release(after), /offset 0, but main has had 700/);
});

test("removing the offset file does not forget its history", () => {
  const { commit, release } = offsetHistory("removed");
  commit("100\n");
  assertRefused(release(commit(null)), /has no android\/version-code-offset\.txt/);
  assertRefused(release(commit("0\n")), /offset 0, but main has had 100/);
});

test("an offset that is not one whole number is refused, and does not block the fix", () => {
  const { commit, release } = offsetHistory("unreadable");
  for (const text of ["", "ten\n", "-1\n", "1.5\n", " 1\n", "1 \n", "007\n", "1\n2\n", "2099999999\n"]) {
    assertRefused(release(commit(text)), /must hold one whole number/);
  }
  const fixed = commit("3\n");
  assert.equal(release(fixed).output, `commit=${fixed}\n`);
});

test("signing waits for the check, builds the checked commit, and the check sees no secret", () => {
  const jobs = Object.fromEntries(
    read(".github/workflows/android-release.yml")
      .split(/^jobs:\n/m)[1]
      .split(/^(?=  [\w-]+:\n)/m)
      .filter((block) => /^  [\w-]+:\n/.test(block))
      .map((block) => [block.trim().split(":")[0], block]),
  );
  assert.deepEqual(Object.keys(jobs), ["check", "release"]);

  assert.match(jobs.check, /^      - id: source\n        run: node scripts\/release-source\.mjs$/m);
  assert.match(jobs.check, /^          fetch-depth: 0$/m);
  assert.match(jobs.check, /^      commit: \$\{\{ steps\.source\.outputs\.commit \}\}$/m);
  assert.doesNotMatch(jobs.check, /environment:|secrets\.|continue-on-error|^\s+if:/m);

  assert.match(jobs.release, /^    needs: check$/m);
  // A job-level condition could let signing start after a failed check.
  assert.doesNotMatch(jobs.release, /^    if:/m);
  const checkouts = [...jobs.release.matchAll(/uses: actions\/checkout@.*\n        with:\n((?:          .*\n)+)/g)].map((m) => m[1]);
  assert.equal(checkouts.length, 1);
  assert.match(checkouts[0], /^          ref: \$\{\{ needs\.check\.outputs\.commit \}\}$/m);
});
