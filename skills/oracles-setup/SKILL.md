---
name: oracles-setup
description: Set up a Gradle or Kotlin Multiplatform repository for oracles with oracles-kt. Add the test dependency and the Gradle plugin, write the agent instructions, install the oracle skills where coding agents find them, and run the first oracle through the gap check. Use when the developer wants to keep the work of a first session (a commit or a pull request), when a repository adopts oracles-kt, or when it upgrades oracles-kt.
---

# Set up a repository for oracles

Do the steps in order. On an upgrade, do steps 2, 4 and 5 again with the new
version, then rerun every oracle and its gap check.

## 1. Read the repository

- `settings.gradle.kts`: the modules, `pluginManagement` and its
  repositories, any version catalog (`gradle/libs.versions.toml`).
- For the module that will hold the oracles: its targets and test tasks
  (`jvmTest` for KMP with a JVM target, `testAndroidHostTest` for KMP
  Android host tests, `test` for a plain JVM or Android module), and where
  its tests live.
- Whether the repository uses `AGENTS.md`, `CLAUDE.md`, or neither.
- Existing oracle files (search for `oracleProperty` and `forAllHistories`).

If several modules could hold the oracle, ask which.

## 2. Add oracles-kt

Find the latest version in
`https://repo1.maven.org/maven2/br/com/zoila/oracles/oracles/maven-metadata.xml`
(`<latest>`). Use the same version for the library and the plugin.

The library, in the test source set that will hold the oracles:

```kotlin
// KMP
kotlin {
    sourceSets {
        commonTest.dependencies { implementation("br.com.zoila.oracles:oracles:<version>") }
    }
}
// plain JVM or Android module
dependencies { testImplementation("br.com.zoila.oracles:oracles:<version>") }
```

The Gradle plugin, for the gap check, in the same module:

```kotlin
plugins {
    id("br.com.zoila.oracles") version "<version>"
}
```

with `mavenCentral()` in `pluginManagement { repositories { … } }` of
`settings.gradle.kts`. If the repository uses a version catalog, add both
there instead, following its style.

Optional settings, only when needed:

```kotlin
oracles {
    testTask = "…"          // default: testAndroidHostTest, else jvmTest, else test
    jvmArgs.add("-D…")      // flags for the mutated test runs (default -Xmx2g)
    pitestVersion = "…"     // pin another Pitest
}
```

Check: `./gradlew :<module>:tasks --all | grep -i oracle` lists
`oracleGaps` and `oracleManifest`.

## 3. Write the agent instructions

Add this block to the repository's instruction file, `AGENTS.md` or
`CLAUDE.md` (create `AGENTS.md` if neither exists). On an upgrade, replace
everything between the markers and keep the rest of the file.

```md
<!-- BEGIN oracles-kt -->

## Oracle tests

This repository tests its design with oracles-kt. An oracle states what the
code promises as laws and checks them against an independent model over
generated histories. Work oracle first, production second.

**Who owns what.** The laws belong to the maintainers: what the code
promises, the authority for each promise, and its limits. Propose a law, but
do not adopt or change one without their approval. Production code that an
oracle owns may change freely as long as every oracle passes: do a good job,
not a minimal one, in proportion to the task.

**How the work goes.**

- **Probe first.** Before proposing anything, call the real code from a
  temporary test and show what it prints. Every law and every finding comes
  with a probe that can be rerun.
- **Propose the laws, then build only the approved ones.** Each law is one
  "For every …" sentence with its authority. An undecided question is a
  limit.
- **Red first.** A bug becomes a law and a history that fail on the
  unchanged code. Then fix production, and show the run going green.
- **Never weaken an oracle:** no `@Ignore`, no filter after generation, no
  loosened comparison, no narrowed `owns`, no lowered `runs` without a
  stated reason.
- **The model never calls the code it checks.** Give each law a calibration:
  a wrong answer the check must reject.
- **Green is not done.** Run the gap check and work every survivor: kill it
  with a history, an observation or a law, remove dead code, or accept it in
  `equivalent` only with a reason about the code that a reviewer can check.
- **Report classes of bugs:** the rule broken and the share of generated
  histories that break it. Never call one minor.

**Skills.**

- To explore an area or find where an oracle would help, read
  `.claude/skills/oracles-explore/SKILL.md` in full and follow it.
- Before you create or change an oracle, or change production code an
  oracle owns, read `.claude/skills/oracles-design/SKILL.md` in full.
- Before you review oracle work, read `.claude/skills/oracles-review/SKILL.md`.
- Before you act on review findings, read
  `.claude/skills/oracles-evaluate-review/SKILL.md`.
- Oracles: `<oracle classes or glob>`. Run one: `<test command>`.
  Gap check: `./gradlew :<module>:oracleGaps --oracle=<fully.qualified.Class>`.

<!-- END oracles-kt -->
```

Use the skills path you choose in step 4. Fill in the placeholders in step 6,
once the values exist.

## 4. Install the skills

The skills live in the oracles-kt repository, under `skills/`, tagged with
each release. Copy them from the tag that matches the version you added in
step 2, so they describe the API the repository has. Offer the developer
these choices; they can pick more than one:

| Choice | Writes | Use when |
|---|---|---|
| **Repository copies** | `.claude/skills/<name>/SKILL.md` and/or `.agents/skills/<name>/SKILL.md`, committed | Everyone who clones the repository gets the skills. The usual choice. |
| **Global copies** | `~/.claude/skills/<name>/SKILL.md` | The developer wants them in every repository. They then go stale on upgrades of single repositories. |

```
v=<version>
for s in oracles-explore oracles-design oracles-review oracles-evaluate-review oracles-setup; do
  mkdir -p .claude/skills/$s
  curl -fsSL "https://raw.githubusercontent.com/azoila/oracles-kt/v$v/skills/$s/SKILL.md" -o .claude/skills/$s/SKILL.md
done
```

- A version before 0.3.2 has no skills: use the 0.3.2 tag, and tell the
  developer the skills may mention API their version lacks.
- Before writing repository copies, check that git does not ignore the
  directory (`git check-ignore .claude/skills .agents/skills`). If it does,
  tell the developer and offer the other directory or a `.gitignore`
  exception.
- Before writing global copies, show the exact paths. If a skill with the
  same name exists, show it and ask. Never overwrite one silently.

## 5. Build the first oracle

If a first session already wrote an oracle, keep it. Otherwise follow
`oracles-explore` until there is one with approved laws. Then check that:

- it has a law block, `Law`s with authority, calibrations, and `owns`
  (an `OracleDeclaration` for the small form);
- it passes: `./gradlew :<module>:jvmTest --tests '<OracleClass>'` (or the
  module's test task), and `allTests` for KMP code that runs on every target;
- no `ScratchProbe` file is left in the repository.

## 6. Run the gap check

```
./gradlew :<module>:oracleGaps --oracle=<fully.qualified.OracleClass>
```

It reads the oracle's manifest, runs Pitest over the owned code with fixed
seeds only, and writes `<module>/build/oracle-gaps/<Oracle>/summary.md` with
Pitest's HTML beside it. Expect minutes, not seconds. Add `--also=<Class>` to
count kills by other test classes as well.

If it fails before mutating: "wrote no manifest" means the oracle is a bare
`forAllHistories` (give it an `OracleDeclaration`) or the test class name is
wrong; "owns nothing" means `owns` is empty; "owns entry names a missing
file" means a path is not relative to the build root. A Pitest failure
prints the last lines of `<module>/build/oracle-gaps/<Oracle>/pitest.log`.

Work the survivors as `oracles-design` step 7 says, then fill in the
placeholders in the instruction block.

## 7. Report

Tell the developer:

- what was added: dependency, plugin, instruction block, skills (where);
- the oracle, its laws, and its result;
- the gap check's totals, and what is still open;
- the exact commands to run an oracle and its gap check;
- anything you could not do, and why.

Leave committing to the developer unless they asked you to commit.
