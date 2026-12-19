---
name: oracles-evaluate-review
description: Evaluate a review of oracle work done with oracles-kt (Kotlin Multiplatform). Keep a lossless ledger of every finding and check each claim against the code. Extend the oracle so it shows each confirmed bug on unchanged production, then fix production and close the bug class. Use when review findings arrive for a branch that touches an oracle or code an oracle owns.
---

# Evaluate a review

Use a review to close the class of bug it reveals, not only the reported
case. A passing reproduction or a complete ledger is a diagnosis. Closure
needs an oracle that rejects the original behaviour and its neighbours.

Before you edit an oracle, load `oracles-design`.

## 1. Write the ledger first

Before you test or edit anything, write an append-only ledger of the raw
review in a scratch file outside the repository (do not commit it unless the
developer asks):

- Give every item a stable id in source order: each finding, footnote,
  non-blocking comment and testing idea.
- Keep the original claim and proposed fix. Do not merge overlapping items:
  cross-reference them.
- Record the file and line, the severity, and the commit you check against.

For each item keep three judgments apart: **is it true** (on the reviewed and
the current commit), **what this change does about it**, and **what lasting
value it has** (a test idea, a law, a cleanup, a later investigation).

Dispositions, and only these: `fixed-now`, `confirmed-open`, `stale` (with the
surviving idea recorded), `refuted` (with evidence), `accepted-design` (only
for behaviour an adopted law or decision covers, cited), `design-decision`
(with the exact question), `duplicate` (linked, unique details kept). There is
no `skip`.

A confirmed in-scope defect stays `confirmed-open` until it is fixed, unless
the developer agrees to postpone it. A deferral records the open work, why
not now, the risk, an owner, and when to resume.

## 2. Sort the findings

For each confirmed behavioural finding:

- **An enforcement gap: fix it, do not ask.** The law is right but the oracle
  does not enforce it, or production breaks it: a missing generator
  dimension, constructed history, observation, a comparison that passes when
  it should fail, a `judge` in the wrong order, or a production defect against
  an adopted law.
- **A law change: present it and wait.** The finding questions what is
  promised: a new or revised law, a new checkpoint, two laws in conflict, a
  rule with no authority. Give the candidate law and its rival, the evidence,
  what each choice changes for callers, and your recommendation.
- **An `equivalent` entry challenged:** try to write the history that tells
  the mutant apart. If you can, remove the entry and kill the mutant. If you
  cannot, record the histories you tried and keep the entry only with a
  reason about the code.

A finding can contain both kinds: fix the enforcement part, present the law
question.

## 3. Plan the oracle changes for the whole review

Findings that look separate often share one missing dimension, schedule,
driver path or observation.

1. Group them by the state, boundary, dimension or observation they share.
2. For each, name the oracle change that would have generated it, and why the
   current oracle missed it.
3. Choose the smallest set of oracle changes that generates every finding.
   Prefer one dimension that reaches several findings and their neighbours to
   one pinned example each.
4. Make those changes first. Run the extended oracle on **unchanged**
   production. Record which findings it reproduces (RED), which it misses,
   and any new counterexamples. A miss means the plan is wrong: revise it.
5. Then fix production, with the oracle as feedback on all findings at once.

## 4. Turn each bug into a family

- **State the causal condition** as one sentence over histories: "For every
  history where a seat frees while two people wait, …". Write one history,
  different from the reported one, that the sentence says also fails, and run
  it.
- **Put it in the generator**: a dimension or constructed history that varies
  the incidental details (counts, order, values, timing) and keeps the
  condition. Keep the reported history as a `Constructed` history, or as a
  pinned `property.replay(history, seed)` test.
- **Search the neighbours**: run with `ORACLE_TALLY=1` and
  `ORACLE_RUNS_MULTIPLIER=10` to see every law the code breaks, and record
  each related failure the reviewer did not report as its own ledger item.
- **Keep a nearby passing case**: a history close to the bug that must still
  pass, so the repair does not reject valid behaviour.

## 5. Use the right evidence

Do not accept or reject a behavioural claim from reading code alone.

| Claim | Evidence |
|---|---|
| Wrong product behaviour | A failing oracle history, or a probe on the same path. |
| A check that passes when it should fail | A calibration (corrupted trace) or a hand mutant the check accepts. |
| Missing generator coverage | Reach counts, or a sample of `generate` showing the case never occurs. |
| Coroutines, timing, lifecycle | A test dispatcher and virtual time, not real delays. |
| Work or performance | Deterministic counts, not elapsed time. |
| Docs or maintainability | Direct source evidence. |

If the current code passes, check whether the review targeted an older
commit, missed a precondition, or found a bug a later change turned into
another one. Mark a claim `refuted` only when a probe reaches the same path
with every stated precondition and disproves it. Otherwise ask the reviewer
for the smallest failing history.

For each confirmed bug: RED on unchanged production, the simplest fix, GREEN
with the neighbours, the original defect put back as a mutant failing the
oracle, and the gap check on the owned code (`oracles-design` step 7). Mark it
`fixed-now` only when both the repair and the oracle coverage are complete.

## 6. Account for the whole law

For each law the review touched: is it in the model and in reachable
histories? Compared at every checkpoint the contract owes? Which calibration
or mutant shows the comparison is sensitive? Which neighbouring laws does the
repair keep? A missing link is open work.

If the branch moves during the evaluation, mark earlier evidence stale and
rerun the affected items.

## 7. Audit for losses

Before the report: go back to the raw review, not your summary; account for
every item; compare each with the final diff; recheck every law against the
final model, histories, driver, check and calibrations; and check the totals:
raw items = fixed-now + confirmed-open + stale + refuted + accepted-design +
design-decision + duplicate (+ agreed deferrals).

## 8. Report

Lead with the law changes that need a decision. Then:

- **Laws:** what the oracle now proves for each, the decisive experiment
  (RED, the neighbour, the mutant), why the suite missed it, what stays open.
- **The ledger:** every item with its disposition, action and lasting value.
- **The review:** its accuracy, depth and signal-to-noise, with evidence.
- **Changes:** what you changed and the exact commands run. Keep RED, the
  mutant's result and the final GREEN separate.
- **Losses:** totals by disposition, and every open evidence or coverage gap.

If asked whether the pull request is ready: `ready`, `not ready` (an
in-scope defect or open decision blocks it), `readiness unproven` (a decisive
witness is missing), or `not assessed`. A complete ledger and a green run do
not make it ready.
