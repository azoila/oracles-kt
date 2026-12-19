---
name: oracles-design
description: Design, write, or change an oracle with oracles-kt (Kotlin Multiplatform). Start from approved potential laws, write the oracle file with its law block, choose a model, build histories that reach the states the laws need, write the driver, check and calibrations, show the evidence the change needs, and close the gaps the gap check reports. Use for a new oracle, an oracle repair, a production change in code an oracle owns, or any change to a model, history generator, driver, or check.
---

# Design an oracle

An oracle states laws, generates the histories where they matter, and checks
the real code against an independent model. Make each law clear enough that
someone could predict an observation without reading production. The code
comes after that.

The API is in the oracles-kt README (`oracleProperty`, `Histories`,
`Constructed`, `Calibration`, `judge`, `forAllHistories`). The KDoc on
`oracleProperty` and `forAllHistories` is the reference. Read the oracle files
already in the repository before you write a new one, and follow their style.

**Work in this order.** The common shortcuts are changing production first,
editing the model to match production, narrowing histories until a failure
goes away, and pinning one example instead of generating it. `oracles-review`
lists them all. Each one is a review finding later.

## 1. Start from approved laws

A new oracle starts from potential laws the developer approved, usually in an
`oracles-explore` session. If none are approved, probe the code and propose
them first, as `oracles-explore` does, and stop for approval.

Decide whether the developer must approve:

- **Strengthening an adopted law** (a missing history, observation, driver
  path, or comparison) reuses the law. Do not ask. Name the law in the
  evidence. Widening histories inside the law's stated domain is
  strengthening.
- **Changing a law** (its promise, domain, checkpoint, or `limits`) needs the
  old and new law side by side, with the probe or failure that shows why.
  Stop for review, then change the law block and the `Law` together.
- **A new law, or a law with no authority,** needs approval. An analogy to
  another rule is not authority.
- **The task already approved the laws?** Do not ask again.

**Production output is evidence, never authority.** A model rule that exists
only because production does it is model hacking. When the law and the code
disagree, the adopted law decides.

### The law block

The oracle file opens with a block comment, written as prose for a
maintainer who knows the codebase. In this order, without labelling the parts:

1. **What the oracle owns**, in one or two sentences: the promise, the public
   entry point and checkpoint where it is owed, and the owned code.
2. **The contract at a glance**: a short code block of public calls and what
   the caller sees, one `call // → result` line each, a condition at the end
   as "when …", `(open)` on an open law. No assertions, no helpers, about five
   lines:

   ```kotlin
   seats.book("ana")   // → true while a seat is free
   seats.book("bo")    // → false when full; bo waits
   seats.cancel("ana") // → the longest waiter takes the seat
   ```

3. **The hook**: the one case where the promise is easy to get wrong. Prefer
   code. "The bus fills, two wait, the first seated cancels: who sits?"
4. **The mechanism**: the two or three moving parts that make the behaviour
   necessary, each with a short name used again in law statements, state names
   and calibration names.
5. **The laws**: each one sentence over its domain ("For every history …"),
   with its source, the edges where it is easy to get wrong, and what a
   caller sees when it breaks.
6. **How the oracle knows**: what the model reads, which histories reach the
   edges, what the driver observes and why, where the check compares.
7. **Limits and open questions**, last, each with its reason about the code.

Keep it to about 40 lines. No session story ("the developer approved", "as the
probe showed"). A developer's decision used as authority is written as
"Decision by <name> (GitHub <login>), <date>: <the rule>", the same in the
`Law`'s `authority`; write the login without `@`.

Keep the law block, the `Law` list and the model in step: a change to one
changes the others in the same commit.

## 2. Freeze what the oracle must preserve

Write down, and keep fixed while you build: the laws and their checkpoints,
the owned code, and the freedoms the contract leaves open (order of
independent events, representation, scheduling). The oracle must accept every
allowed choice.

Do not weaken a comparison, history or law in the same step that clears a
failure. Each weakening is its own decision with its own reason.

Before you trust a model, list its actions, state and observations, and give
each one the law it serves. Rebuild the known examples (docs, issues,
existing tests) with your histories and model. A known example the model
cannot reproduce shows a missing part or a wrong rule.

## 3. Choose the model

Build the strongest model the laws need: one that predicts every observation
the laws speak about. Pick the first style that can state the law:

1. **A pure function** from the plan to the expected observation. The default.
2. **A naive reference structure** (a `List`, a `Map`, a sorted copy) for a
   data structure with a simple abstract view, compared at each checkpoint.
3. **A transition table** (`from, event, guard, to, effect`) for a lifecycle
   with named phases.
4. **A pure step function** `(state, action) -> Pair<state, expected>` for a
   stateful API without phases.
5. **Relations between runs** (round trip, incremental equals recompute,
   order independence) when the exact output is hard to compute. Each
   relation needs a calibration.
6. **The allowed set** when the contract allows several outcomes. Accept any
   member; never pick the one the code happens to choose.

Rules:

- **The model never calls the code it checks.** It does not import owned
  classes or functions, and it does not reuse production helpers. Sharing an
  input type with no behaviour (an enum, a plain data class) is fine.
- The model is pure: plan in, expectations out, no hidden state, no reads of
  the trace or the driver.
- Reach is `reached: (P) -> Set<String>`, a predicate over the plan. It is
  not a side effect in the model.
- Each model rule traces to a law or its authority.
- No expected values captured from production (snapshots, golden files from
  a run).
- No branching on a case name or literal id from the generator.

Every law, model field and branch needs a witness: a legal history the other
laws allow and this law rejects, or two states that differ only in this field
and give different observations later. A branch with no witness goes. Keep the
laws simple and put the effort into the generators.

## 4. Build histories that reach the laws

- **Legality lives in `generate` and `resolve`.** Generate only legal
  histories; never filter them afterwards. Normalise drawn values in
  `resolve`, so failures shrink to plain plans. Narrowing what `generate`
  produces removes histories from the claim: that is a law change, with a
  reason.
- **Write a shrinker.** `Histories(generate, shrink)`: use `listShrinks` for
  lists (with an element shrinker such as `intShrinks`) and `copy` for the
  rest. A failure that cannot shrink is hard to read. `events(grammar, min,
  max)` gives both for event lists.
- **Cover the law's whole domain.** A mutant can only show what histories
  vary. If `generate` covers part of the domain the law claims, widen it or
  say so in `limits`. Check each claim in the law against a dimension of
  `generate`.
- **Declare the states a law needs**, and give each a `Constructed` history
  that enters it. `validate()` refuses a constructed history whose plan does
  not reach what it says, and a declared state no constructed history enters.
  Constructed histories must be ones `generate` could draw.
- **Never raise `runs` to reach a state.** Construct it. Need a state N times?
  Give it N constructed histories.
- **Read the reach counts** printed for each seed set. A rare state needs a
  constructed history or new generator weights, not more runs.
- **Budget.** Start `runs` at 100 for a fast synchronous driver, 25 to 50 for
  one that drives coroutines or I/O. The gap check runs the oracle once per
  mutant, so keep each oracle to a few seconds. Run long sweeps with
  `ORACLE_RUNS_MULTIPLIER=<k>`, not by raising `runs` in the file.
- **Fixed seeds.** Keep at least one (`DEFAULT_SEED` by default). The gap check
  plays only fixed seeds (`ORACLE_FIXED_ONLY=1`), so a failure only the random
  seed finds must be kept as a constructed history, or replayed in a pinned
  test with `property.replay(history, seed)`.
- Lowering `runs`, removing a fixed seed or removing a constructed history is
  a weakening. Give the reason in the change.

## 5. Write the driver, the check and the calibrations

**The driver** `(plan, run) -> Unit` plays the plan against the real code:

- It calls the public entry point and records what a caller can see with
  `run.observe(checkpoint, value)`. Observe return values, not only the final
  state: a final state can hide a wrong intermediate answer.
- `run.note(event)` adds a line to the failure report. Note each step.
- Observations are compared with `==`. Record data classes, lists, maps,
  strings and numbers. Convert arrays (`Array`, `ByteArray`, `IntArray`) to
  lists: arrays compare by identity, so two equal arrays never match.
- Catch the errors the contract defines and observe them as values, so the
  check can judge them. Any other throw becomes a `crash` failure.
- Throw `LawViolation(law, message)` only for a law the driver itself must
  judge mid-run (a call that should return but hangs a bounded loop, say).
  Prefer observing and letting the check judge.
- Use `run.random` for any random choice inside the driver, never a global
  `Random`, so a seed replays exactly.
- Wait on events, never on the wall clock. For coroutines, use a
  `TestScope`/`StandardTestDispatcher` and `testScheduler.advanceUntilIdle()`
  or `advanceTimeBy(…)`; the driver is not a suspend function.
- Release what it creates (files, databases, scopes).

**The check** `(plan, trace) -> Verdict` is the only place that judges the
model against the trace. Use `differs(checkpoint, law, observed, expected,
message) ?: pass`, or `judge { differs(…); holds(…) }`. `judge` returns the
first comparison that disagrees, so order them from the narrowest law to the
broadest: put a full-state comparison last, or it will claim every failure
and a calibration aimed at a narrower law will be reported under the wrong
law. A check whose only assertion is "did not throw" stands in for a richer
law; use it only when the law is exactly that.

**Calibrations.** Give each law at least one `Calibration(name, law,
history, corrupt)`: the trace of a constructed history, corrupted the way a
real bug would, which the check must reject under exactly that law.
`verify()` reports a calibration the check misses, one seen under another
law, and one whose history already fails on the real code. Name each
calibration after the bug it stands for.

**Ownership.** `owns` lists the production code whose promises the laws
state: `path/to/File.kt` (every function in it) or `path/to/File.kt#function`
(that function only; its callees are not mutated). Paths are relative to the
root of the build. Own only what the laws cover. Narrowing `owns` to make a
gap go away is a law change, never a fix.

**Which form.** Use `oracleProperty` when the laws compare observations with
a model. Use `forAllHistories` + `law(…)` for long event histories over a
stateful harness that judges as it drives; give it an `OracleDeclaration`
with `laws` and `owns`, so the gap check can read its manifest. The small form
has no calibrations or reach: prove its sensitivity with a hand-made mutant
(step 6).

Run the oracle after each edit: `./gradlew :<module>:jvmTest --tests
'<OracleClass>'` (Android: `testAndroidHostTest`; KMP code that runs on every
target: `allTests` before you finish). Run the repository's lint and fix every
report.

## 6. Show the evidence that fits the change

| Work | Evidence |
|---|---|
| **Fix a defect** | The extended oracle fails on unchanged production (RED). The fix passes (GREEN). Neighbouring laws still pass. The original defect, as a mutant, fails the oracle. |
| **Refactor without changing behaviour** | Oracle files unchanged or only strengthened; they pass on old and new code with the same seed; the gap check's survivors do not grow. No RED expected. |
| **Add or strengthen an oracle over correct code** | Production passes. Each calibration and a mutant fail the intended law. No RED expected. |

To fix a defect:

1. Extend the oracle and run it on **unchanged** production. It must fail on
   the defect, under the law you expect. A crash or an `OracleDataError` is
   not RED: fix the oracle first.
2. Change production, rerunning the oracle after each attempt.
3. Run again: GREEN.
4. Put the original defect back by hand (or `git stash` the fix) and show the
   oracle fails. That is the mutant.

A later run does not make up for a skipped RED.

**Clean up once GREEN.** The oracle now protects the laws: refactor the code
around the change instead of adding a branch beside an old one, remove flags
and paths no law needs (after ruling out a missing history, step 7), and
prefer a change that shrinks the code. For a larger cleanup, offer two or
three designs that pass the same oracle and let the developer choose.

## 7. Close the gaps

Run the gap check on the oracle:

```
./gradlew :<module>:oracleGaps --oracle=<fully.qualified.OracleClass>
```

(or `path/to/oracles-kt/gap-check/gaps.sh <OracleClass>` without the plugin).
It mutates only the owned code, runs the oracle's JVM-side tests on fixed
seeds, and writes `<module>/build/oracle-gaps/<Oracle>/summary.md`: per
function, mutants killed, survived, not reached ("no coverage"), on a Kotlin
null branch, compiler-generated, or accepted.

Work every **survived** and **no coverage** row:

- **Not reached**: no history runs that line. Add a generator dimension or a
  constructed history that does.
- **Survived**: the line runs, but nothing the check sees changes. The mutant
  shows a missing history (both branches agree on every generated input: add
  one where they differ), a missing observation (the driver does not record
  the effect: record it), a missing law, or dead code.
- **Dead code**: rule out the other three first. Then remove it in the same
  change and give the contract's reason no legal history can observe it.
- **Null branch and compiler-generated** rows are listed but not counted.
  Glance at each: a null branch the contract cares about is a missing
  history.
- **Equivalent**: only when the mutant changes the code but no legal history
  can tell the difference, and you can say why in terms of the code. Write it
  in `equivalent = listOf("File.kt | code fragment | why")`. "Unobservable",
  "out of scope" or "minor" is not a reason. Before you accept one, try the
  histories and observations that could kill it, and say what they showed.
  Reviewers challenge every entry.
- **A gap in a function you changed counts** even if it was there before.
- **A stated limit does not close a gap.** If a survivor differs only on
  inputs the law's `limits` leave out, report it and recommend widening the
  law and the generator.
- **Three or more survivors in one function**: stop adding histories one by
  one. List the function's parts and the law each serves; a missing law or a
  wrong model shape is likely.
- **Few mutants on a law's decision** is weak evidence. Write a hand mutant
  for it (change the code, run the oracle, revert) and report the result.

Rerun the gap check after each round, until every survivor is killed,
removed, or accepted with its reason.

## 8. Report the evidence

The evidence counts as a set. Give the items for the kind of change:

- **Laws:** each law and its authority; reused, changed, or new.
- **Reach:** each declared state and how many histories entered it.
- **Before and after:** RED on unchanged code and GREEN after (defect); the
  same oracle passing on old and new code (refactor); production passing (new
  oracle).
- **Mutant and calibrations:** the original defect as a mutant and the law
  that rejected it; each calibration's result.
- **Gaps:** the gap check's totals, and each accepted equivalent with its
  reason.
- **Limits:** what the evidence does not cover.

Put the evidence in the pull request description. When review findings
arrive, load `oracles-evaluate-review`.
