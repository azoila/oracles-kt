---
name: oracles-review
description: Review oracle work done with oracles-kt (Kotlin Multiplatform). Challenge whether an oracle enforces its laws, whether they are the right laws, and whether the work took a shortcut. Use for a new or changed oracle, a production change in code an oracle owns, a new accepted equivalent mutant, or a proposed change to what an oracle promises.
---

# Review oracle work

Ask two questions: does the oracle enforce its stated laws, and are they the
right laws to promise? A passing oracle can coexist with a wrong law. A
failing one can coexist with correct production.

Read `oracles-design` before you judge: it states the rules this review
checks. The repository may add its own review rules in `AGENTS.md`,
`CLAUDE.md` or its own review skill. Apply both.

## 1. Rebuild one observation yourself

- Follow each law's `authority` to its source and read the promises next to
  it there. The oracle can leave out an obligation it should check.
- From the contract alone, without reading production, predict one
  observation for one history.
- Then trace what the oracle does with that history: the model's rule, the
  generated or constructed histories that reach it, the production path the
  driver calls, what it observes, and the comparison in the check.

Every model output a law speaks about must reach a comparison at its
checkpoint. A final state can hide a wrong intermediate answer.

## 2. Check the order of the work

These are the shortcuts. Report each one as a finding. A change that contains
one is not ready.

| Shortcut | What to look for |
|---|---|
| **Law after code** | An oracle with no approved laws, a `Law` with no real authority, or a law block that disagrees with the `Law` list or the model. A law block that lists law ids instead of prose. |
| **Law as examples** | A law written as a list of cases, not one sentence over its domain. |
| **Production first** | A defect fix in owned code without a RED run of the extended oracle on the code before the fix. A later run does not count. |
| **Unproven refactor** | A refactor of owned code without the same oracle passing on old and new code and a gap check that did not grow. |
| **Re-asking an adopted law** | Stopping for approval to strengthen enforcement of a law already adopted. |
| **Model hacking** | A model rule changed to match production output without an authority. |
| **Model calls production** | The model imports or calls owned code or production helpers. |
| **Unreachable claim** | A claim about a state no constructed history enters, or a reach count nobody read. |
| **Quiet exclusion** | A filter after generation, a narrowed `generate`, a relaxed comparison, a `@Ignore`, a removed law, a narrowed `owns`. |
| **Pinned only** | A fixed example where the law needs a generator dimension. |
| **Lowered budget** | Fewer `runs`, a removed fixed seed, or a removed constructed history, without a reason. |
| **Inserted, not refactored** | A production change that adds a branch or flag beside a similar old one, or leaves code no law needs. |
| **Unit test in an oracle file** | An ordinary `@Test` with a fixed expected answer in an oracle class. A pinned `property.replay(…)` regression is fine. |
| **"Pre-existing" as a dismissal** | A reachable counterexample labelled older than the change and left without a fix or a decision. |
| **No mutant** | A claim that a defect is closed, without the defect put back as a mutant and failing the oracle. |
| **A cheap equivalent** | An `equivalent` entry whose reason is "unobservable", "out of scope", "minor", or a stated limit, or one added with no record of the histories tried to kill it. |

## 3. Look for what the tools cannot see

Validation, reach counts, calibrations and the gap check miss these. Look
across the whole oracle, not only the diff. This is your main job.

- **Run but not checked.** A history runs the code, but the check never
  compares its effect. Name a line the oracle owns and the mutant on it that
  would survive.
- **A model that copies production.** The model mirrors production's
  branches or helpers, so both agree on the same wrong answer. Compare its
  structure with production, not only its results.
- **A generator narrower than the law.** The law claims a value, action or
  case `generate` never produces: a type never drawn, a size bound that makes
  part of the range unreachable, an exclusion stated in prose but missing
  from `limits`.
- **An easy declared state.** `reached` marks a state with a weaker condition
  than the one the law needs, so its count rises without the histories
  entering the interesting case.
- **A late or coarse checkpoint.** The check compares only at the end, or a
  summary, so a wrong intermediate answer disappears.
- **A `judge` in the wrong order.** A broad comparison before a narrow one
  takes every failure, so a law can never be reported, and its calibration
  passes only because the corruption happens to touch nothing else.
- **A calibration nobody would write as a bug.** A corruption no plausible
  implementation could produce proves little. Each one should name a real
  failure mode.
- **Arrays in observations.** An `Array` or `ByteArray` compared with `==`
  never matches, or a check that converts only one side passes trivially.
- **A limit that hides in-scope work.** A `limits` entry excludes a legal case
  the law promises.
- **A dismissed survivor.** A survived or no-coverage mutant left
  unexplained, or accepted in `equivalent` without a reason about the code.
  A survivor shows a missing history, observation or law, or dead code,
  unless the reason really holds. Check each `equivalent` entry yourself: try
  to write the history that tells the mutant apart.
- **Wall-clock waits.** A driver that sleeps or uses real time instead of a
  test dispatcher. Its result depends on load.
- **A crash counted as a kill.** A mutant that makes the driver throw is
  killed under `crash`, not by a law. If a law depends on that path, the
  driver should observe the error and the check should judge it.

## 4. Challenge the design

Ask of every model and generator:

- **What does each distinction contribute?** For each law, model field and
  branch, is there a legal history that needs it? If not, it can go.
- **Is the complexity in the right place?** Laws simple, generators as
  elaborate as needed.
- **Did the domain shrink?** A changed generator bound or `resolve` rule
  removes histories from the claim. That is a law change and needs a reason.
- **Does the oracle keep the contract's freedoms?** Where the contract allows
  several outcomes, the model must accept the allowed set. An oracle that
  accepts only the current choice is a finding.

When you can, ask a fresh reviewer for an independent pass: give it the work,
the sources and the task, but not the author's verdict. Label a self-review
as one.

## 5. Report findings

For each finding give:

1. the claim you challenge,
2. its source or authority,
3. the smallest legal witness, or the concrete design consequence,
4. the evidence status: run, read from source, or proposed experiment,
5. the repair, or the next experiment.

- **A confirmed bug:** say why the oracle missed it and name the smallest
  general improvement: a generator dimension, an observation, or a law. A
  pinned example alone is not the repair.
- **Defects and proposals stay separate.** A defect breaks an accepted
  contract. A proposal changes it, and must name its reason and its cost.
  Existing behaviour does not prove itself correct.
- **A crash or a setup failure is not a kill.**

Report what you can support and what stays uncertain. Do not invent findings
to look thorough.

If the review leads to oracle edits, load `oracles-design`. To act on the
findings, load `oracles-evaluate-review`.
