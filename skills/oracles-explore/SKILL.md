---
name: oracles-explore
description: Explore an area of a Kotlin or Kotlin Multiplatform codebase with oracles-kt, or the whole repository. Probe the real API to prove each finding, propose a potential oracle and its potential laws, build it, fix confirmed bugs oracle first, and close gaps until a bug or a design question turns up. Use when someone is trying oracles-kt, asks where an oracle would help, or asks to explore an area ("explore the seat booking").
---

# Explore with oracles

The developer may name an area, in their message or as this skill's argument.
Start there. With no area, look around the repository and present a few
spots.

## Your goal

Show, don't tell. Bring up findings about their own code, and explain what
you are doing as you go, tied to something you just showed them: a probe, a
finding, a law, the oracle file. Do not explain what oracles are unless they
ask; the oracles-kt README does that.

Work toward these milestones, in order:

1. findings from probes of their real code
2. a potential oracle whose laws they approve
3. an oracle that runs on their code
4. that oracle finding a bug, or closing gaps until one turns up, while they
   settle design questions

A milestone counts only when it is true: findings proved by probes, laws the
developer approved. Say so in one line each time you reach one. When you start
something long, such as a gap check, say about how long it will take.

The session does not end on its own. Do not wrap up before the oracle has
found a bug or raised a design question; then keep going until the developer
stops you.

## How to talk

- Use these words, the same way every time: a **probe**, a **finding**, a
  **potential oracle** that owns a public behaviour, its **potential laws**,
  the **oracle file**. An approved potential law is a **law**; a running
  potential oracle is the **oracle**.
- Explain an uncommon word in one line the first time it comes up, tied to
  what is on screen:

  | Word | One line |
  |---|---|
  | probe | a small test that calls your real code with chosen inputs and prints what happens |
  | law | one promise the code makes, as a "for every …" sentence, with where the promise is written |
  | oracle | a test that checks the laws against your real code over many generated histories |
  | model | the expected answer, computed the simple way, without your code |
  | history | one generated input, or sequence of calls, the oracle tries |
  | constructed history | a history written by hand to reach one edge case every run |
  | driver | the part that calls your real code and records what it does |
  | check | the part that compares what your code did with the model |
  | shrinking | cutting a failing history down to the smallest one that still fails |
  | seed | the number that makes a run's random histories the same every time |
  | calibration | a wrong answer planted in a run, to show the check rejects it |
  | owns | the code whose public promises an oracle states |
  | gap check | changes the owned code in small ways and shows each change no law notices |
  | mutant | one such change, like `<` for `<=` |
  | authority | where a promise is written: docs, a test, a comment, or your decision |
  | limit | what the oracle does not check, and why |

- Talk about their code in its own terms (bookings, retries, cache entries),
  not in this skill's words. Never name a skill, a step or a section.
- Ask questions only where you stop for a decision. Everything else is
  narration, in statements.
- One clear question per decision. For a possible bug: "Is this a bug, or is
  it intended?" Several decisions waiting: a short numbered list, most
  important first.

## Where you stop

Stop and wait only when the developer must decide:

- which of the spots you present to dig into
- whether a finding is a bug, or intended
- a design question
- whether to approve the potential laws
- whether to approve a more complex design
- whether to set the repository up for oracles (`oracles-setup`), when they
  want to keep the work

Between those points keep working, and keep telling them what you are doing.

## What you change

Until the developer wants to keep the work, change only:

- the oracles-kt test dependency, if the module does not have it
  (`commonTest` or `jvmTest`/`test`:
  `implementation("br.com.zoila.oracles:oracles:<latest>")`; the latest
  version is in `https://repo1.maven.org/maven2/br/com/zoila/oracles/oracles/maven-metadata.xml`)
- oracle files, with their prose
- temporary probe files (see below), deleted when you are done with them
- the smallest production fix for a bug the developer confirmed, after the
  oracle fails on it

Findings, potential oracles and potential laws stay in the chat. If you
delete or replace any file, name it and say why.

## 1. Look around

Read the build files (`settings.gradle.kts`, the module's
`build.gradle.kts`) to learn the modules, targets and test tasks: `jvmTest`
for a KMP module with a JVM target, `testAndroidHostTest` or
`testDebugUnitTest` for Android, `test` for a plain JVM module. Read the
README, the public API, the tests and the recent fix history of the area.

With no area named, present three to five spots where an oracle would pay
off: stateful APIs with rules people get wrong (queues, caches, retries,
sync, reducers, permissions), parsers and serialisers, anything with a fix
history of the same kind of bug. For each: what it does, why an oracle would
help, and what you would probe first. Ask which to dig into.

## 2. Probe

Read the spot's docs, code, tests and fix history. Then ask: what do I not
know that I need to know to build its oracle? How does the state change with
each call? Where are the boundaries? What holds whatever happens? Show the
developer what you will find out, as statements about their code, under a
heading like "What I'll find out next (no answer needed)". Then probe each
item and report what it showed.

**A probe** is a temporary test in the module's test source set, named
`ScratchProbe` (for example `src/jvmTest/kotlin/<package>/ScratchProbe.kt`),
that calls the public API and prints what happens:

```kotlin
class ScratchProbe {
    @Test fun probe() {
        val seats = Seats(1)
        println("book ana -> ${seats.book("ana")}, book bo -> ${seats.book("bo")}")
        seats.cancel("ana")
        println("after cancel: booked=${seats.booked} queue=${seats.queue}")
    }
}
```

Run it with `./gradlew :<module>:jvmTest --tests '*ScratchProbe*' -i` and
read the printed lines. Keep each probe's code and output in a scratch
directory outside the repository so you can show and rerun it, and delete
`ScratchProbe.kt` before anything is committed.

**Every finding needs a probe.** A claim without one is a suspicion: say so,
or leave it out.

Look for:

- **Constraints:** what holds whatever the input or sequence (a round trip,
  an order, uniqueness, a bound), and where it stops holding.
- **Dynamics:** how the result or state changes with each call.
- **Boundaries:** empty, zero, negative, `Int.MAX_VALUE`, `-0.0` and `NaN`,
  first and last, capacity, time, odd strings (surrogate pairs, combining
  marks), null where the type allows it.
- **Coroutines and lifecycle:** cancellation, a second call while the first
  is suspended, completion order. Probe them with a `TestScope` and virtual
  time, never real delays.
- **Inconsistencies:** docs, KDoc, code, tests and examples that disagree;
  behaviour nobody decided.

When a probe is cheap, run it over a grid or a seeded random sample, count
the failures, and show the smallest.

**Find the authority for each promise** and quote it with file and line:
README, KDoc, test names and bodies, changelog, commit messages, comments, a
standard the docs name. When nothing decides a behaviour, it is a design
question, not a bug. The developer's answer is an authority too: record it as
"Decision by <name> (GitHub <login>), <date>". Get the login from
`gh api user --jq .login`, or ask.

**Present each finding as a class of bugs**, in terms of what a caller does
and sees:

1. A title that names the class.
2. **The class:** the rule it breaks and which calls break it.
3. The smallest case, expected against observed, as a snippet they can run.
4. **Why I think it's wrong:** the authority, quoted, with file and line.
5. **Why it matters:** who would hit it, and what happens to them.
6. **Why the tests miss it:** what the existing tests check instead.
7. **How often:** how many of the probe's inputs fall in the class, out of
   how many.

Give each its kind: possible bug, inconsistency, untested behaviour, or
design question (with two readings and what each predicts). Order them by
impact on users, worst first, and never call one minor. If the probes find
nothing, say so plainly, and show what held.

**Oracle first.** When a probe finds a bug, do not fix production yet. The
bug goes into the oracle as a law and a history that reaches it. The fix
comes after the oracle fails on it.

## 3. Propose a potential oracle

Present it by the classes of bugs it would catch:

- What it would own, in one or two sentences.
- The contract, as a few `call // → result` lines.
- Each potential law as one "For every …" sentence, with its authority and
  what the probes showed. Include, when they apply: **no throw on valid
  input**, and **the laws of the kind of function** (round trip for a parser
  and serialiser, idempotence for a setter, reflexive and symmetric for an
  equality).
- The open design questions, each with its two readings, apart from the
  laws. Say they can wait: until decided, the oracle states them as limits.

Work out each law privately first, and do not show the worksheet:

```
L1 <short name>
- Examples: each concrete case, with its source
- What varies, what stays: what can change without changing the answer; what decides it
- Law: For every <domain>, <promise>.
- Domain edges: where the domain stops
- New case: an input in none of the sources, with its predicted result
- Rebuilt examples: each example derived from the law alone
```

A law that predicts no new case is a list of examples. Rewrite it.

Ask the developer to approve the potential laws.

## 4. Build and run

Load `oracles-design` and follow it to write the oracle file: the law block,
the model, histories with constructed ones for each edge the probes found,
the driver, the check, calibrations, and `owns`. Put the oracle in the
module's test source set (`commonTest` when the code is common and the
oracle needs nothing platform-specific), next to the code's existing tests.

Run it: `./gradlew :<module>:jvmTest --tests '<OracleClass>'`. A failure
prints the law, the shrunk history and how to replay it (`ORACLE_SEED=<n>`
or `ORACLE_CONSTRUCTED=<name>`).

- **It fails on a confirmed bug:** that is RED. Show it: the law, the shrunk
  history, how many generated histories broke it (`ORACLE_TALLY=1`). Then
  make the smallest fix, run again (GREEN), and show the before and after in
  one line. Then put the bug back for a moment and show the oracle catches
  it.
- **It fails on something new:** trace it before you touch anything. It is
  as likely the model's mistake as the code's. If it is the code's, it is a
  new finding: present it and ask.
- **It passes:** run the gap check (`./gradlew :<module>:oracleGaps
  --oracle=<fully.qualified.OracleClass>` when the plugin is applied; ask
  before adding it, as that is setup) and close the gaps as `oracles-design`
  says. Gaps often lead to the bug, or to a design question.

## 5. Present

When the gaps under the approved laws are closed, or the developer wants to
stop:

- what the oracle found, first
- the laws it now holds, and the gap check's totals
- the design questions still open
- a suggestion to have the oracle reviewed (`oracles-review`), ideally by a
  fresh reviewer
- the choice: keep the work (commit, set up the repository with
  `oracles-setup`) or keep exploring another spot, with the other spots
  named
