# oracles-kt

Behavioural oracles for Kotlin Multiplatform. An oracle states what a feature
must do as **laws**, checks them against an **independent model** over
**generated histories**, proves its check can see bugs with **calibrations**,
and proves its tests can catch them with a **gap check** (mutation testing
limited to the code the oracle owns).

The method and the shape of the API follow
TanStack Oracles (`@tanstack/oracles`, MIT), written for TypeScript and Vitest. This is an independent Kotlin
implementation, not affiliated with TanStack.

Targets: JVM (and Android host tests through it), iOS, macOS, Linux. No
runtime dependencies.

```kotlin
// build.gradle.kts, from Maven Central
commonTest.dependencies {
    implementation("br.com.zoila.oracles:oracles:0.3.1")
}
```

## A property

```kotlin
private val property = oracleProperty(
    id = "seats",
    laws = listOf(
        Law("S1", "Never more people seated than seats.", authority = "spec 2026-12-08"),
        Law("S2", "A freed seat goes to whoever has waited longest.", authority = "spec 2026-12-08"),
    ),
    histories = Histories(generate = { r -> randomPlan(r) }, shrink = { p -> listShrinks(p.steps).map { p.copy(steps = it) } }),
    resolve = { it },                                  // drawn history → the plan both sides read
    driver = { plan, run ->                            // the real code, recorded
        val seats = Seats(plan.capacity)
        plan.steps.forEach { run.note(it.toString()); it.applyTo(seats) }
        run.observe("state", State(seats.booked.sorted(), seats.queue))
    },
    check = { plan, trace -> judge {                   // the record against the model
        holds("state", "S1", (trace.at("state") as State).seated.size <= plan.capacity, "overbooked")
        differs("state", "S2", trace.at("state"), model(plan), "the queue was not honoured")
    } },
    reached = ::reached,                               // which interesting states a plan enters
    constructed = listOf(Constructed("the incident", setOf("a freed seat with people waiting"), incidentPlan)),
    calibrations = listOf(Calibration("the newest waiter jumps the queue", "S2", "the incident") { trace -> jumpQueue(trace) }),
    owns = listOf(
        "src/commonMain/kotlin/sample/Seats.kt",       // what the gap check may mutate
    ),
)

@Test fun seats() { property.verify() }
```

`verify()` runs, in order:

1. **Validation.** Every constructed history must enter the states it names
   (by `reached`), every declared state needs a constructed history, every
   calibration must name a known law and history. An oracle that contradicts
   itself throws `OracleDataError` before anything runs.
2. **Constructed histories**, hand-built — usually the incidents.
3. **Generated histories** under each fixed seed and one random seed, with a
   reach count per state. A failure is shrunk while the same law still fails.
4. **Calibrations**: the constructed history's trace, corrupted the way the
   bug would, must fail with the named law. A calibration whose history
   already fails on the real code is reported, since it proves nothing.

A driver that throws `LawViolation` fails that law; any other throw is a
`crash` failure, never an escaped exception. `property.replay(history, seed)`
judges one history, for a pinned regression test.

### Environment

| Variable | Effect |
|---|---|
| `ORACLE_SEED=<n>` | replay one generated history (the failure prints it) |
| `ORACLE_CONSTRUCTED=<name>` | run only that constructed history |
| `ORACLE_RUNS_MULTIPLIER=<k>` | draw k times more histories |
| `ORACLE_TALLY=1` | keep going after a failure; report the first failure of every law |
| `ORACLE_FIXED_ONLY=1` | play only the fixed seed sets, so every run plays the same histories (the gap check sets it) |
| `ORACLE_MANIFEST_DIR=<dir>` | `verify()` first writes the declaration to `<dir>/<id>.json` (JVM) |
| `ORACLE_MANIFEST_ONLY=1` | with the above, stop after writing; run nothing |

### Manifest

`property.manifest()` returns the declaration as JSON: id, laws, states,
constructed histories, calibrations, `owns`, `equivalent`, runs and seeds.
`OracleDeclaration.manifest()` writes the same format for the small form
(`"form": "histories"`, with laws, `owns` and `equivalent`).
Tools read it instead of parsing the oracle's source; the gap check does.

## The small form

For oracles that judge laws inline while they drive (long event histories over
a stateful harness), `forAllHistories` + `law(...)` + `grammar(...)` give
seeded generation, delta-debugging shrinking and replay without the
declaration:

```kotlin
private val ops = grammar(3 to Op.Inc, 3 to Op.Dec, 1 to Op.Reset)

@Test fun counter() = forAllHistories("counter", 500, { r -> ops.history(r, 5, 40) }) { seed, events ->
    val h = History(seed, "counter")
    for (op in events) { h.note(op.name); impl.apply(op); model.apply(op)
        law("C1", h, impl.value == model.value) { "value ${impl.value}, model ${model.value}" } }
}
```

Both forms play one set of histories per fixed master seed (`DEFAULT_SEED`
unless declared otherwise), the same every run, then one set from a random
master seed.

To give the gap check (and other tools) a manifest, declare what the oracle
owns and pass the declaration before the play function:

```kotlin
private val declared = OracleDeclaration(
    id = "counter",
    laws = listOf(Law("C1", "The value is the sum of the steps since the last reset.", "spec 2026-12-08")),
    owns = listOf("src/commonMain/kotlin/…/Counter.kt"),
    equivalent = listOf("Counter.kt | decs = 0 | a reset clears it anyway"),
    // fixedSeeds = listOf(…),   // default: listOf(DEFAULT_SEED)
)

@Test fun counter() = forAllHistories("counter", 500, { r -> ops.history(r, 5, 40) }, declared, ::play)
```

## Gap check

With the Gradle plugin (on Maven Central: keep `mavenCentral()` in
`pluginManagement { repositories { … } }`), in the module that holds the oracle:

```kotlin
// build.gradle.kts
plugins {
    id("br.com.zoila.oracles") version "0.3.1"
}

oracles {
    jvmArgs.add("-Djdbc.drivers=org.sqlite.JDBC")   // optional: flags for the mutated test runs
}
```

```
./gradlew :app:oracleGaps --oracle=com.example.SeatsOracle [--also=com.example.MoreTests]
```

`oracleGaps` first runs `oracleManifest` — the oracle's test, filtered to that
class, with `ORACLE_MANIFEST_ONLY=1` — to read what the oracle owns, then Pitest
(resolved in your build; set `oracles { pitestVersion = "…" }` to pin another)
over the module's JVM-side tests (`testAndroidHostTest`, else `jvmTest`, else
`test`; `oracles { testTask = "…" }` to choose). It writes
`build/oracle-gaps/<Oracle>/summary.md` and Pitest's HTML beside it. Needs
oracles-kt 0.2.0 or later in the tests (the manifest).

Without the plugin, the script does the same from a checkout of this repo:

```
path/to/oracles-kt/gap-check/gaps.sh com.example.SeatsOracle
```

Run from the root of the build holding the oracle. It runs the oracle's test
once with `ORACLE_MANIFEST_ONLY=1` to read its `owns` from the manifest, runs Pitest (command line, through a Gradle init
script; the consumer's build files are untouched) over that oracle's JVM-side
tests — the Android host tests when the module has Android code, else `jvm()`
tests — mutating only the owned files and functions, and writes
`<module>/build/oracle-gaps/<Oracle>/summary.md`: per function, mutants
killed, survived, not reached, on a Kotlin null branch, compiler-generated, or
accepted. Compiler-generated mutants are Kotlin plumbing rather than the code as
written — code inlined past the end of the file, the coroutine state machine's
`throwOnFailure`, a null returned where a Unit function ends, a conditional on a
line with no condition in it — and, like null branches, are listed but not
counted as needing a look. The
mutated runs play only the fixed seed sets (`ORACLE_FIXED_ONLY=1`), so two
runs over the same code give the same report.

Survivors judged equivalent go in the property's
`equivalent = listOf("File.kt | code fragment | why")`. `owns` and
`equivalent` are ordinary values: constants and shared lists work. (A bare
`forAllHistories` without an `OracleDeclaration`, or an oracle built against
oracles-kt 0.1.0, writes no manifest; the gap check then falls back to reading
literal `owns`/`equivalent` lists from its source.) A survivor is a grammar gap, a missing calibration, an output
no law covers, or an equivalent mutant — judged, never assumed.

The script needs Python 3 and a Gradle wrapper in the consumer build.

## Writing an oracle

1. **Probe** the feature with scratch programs; look for histories that break an intuitive promise.
2. **Report findings** as potential bugs; the product owner decides: bug, limitation, or intended.
3. **Write the laws** with their authority and limits.
4. **Oracle first**: model, histories, driver, check; watch the approved bugs fail.
5. **Fix**, then **gap check**, then close the gaps.

Rules worth keeping: the model never calls the code it checks; observe errors
instead of letting them escape; check both directions of a law ("never when
not allowed" and "always when required"); normalise drawn values in `resolve`
so histories shrink plainly; trace a failure before fixing — once fixes are in,
it is as likely the model's as the code's.

## Samples

`samples/` holds a small feature and its oracle (`SeatsOracle`), also the
target the gap check is tried on.

## Building

```
./gradlew :oracles:jvmTest :samples:jvmTest
./gradlew :oracles:publishToMavenLocal
```

To work on the kit from an app, include this checkout as a composite build
(`includeBuild("../oracles-kt")` in the app's `settings.gradle.kts`); Gradle
then uses it in place of the published artifact.

## Releasing

Set `version` in `build.gradle.kts`, commit, and push a tag `v<version>`. The
release workflow runs the tests and publishes every target to Maven Central
from a macOS runner (the iOS and macOS targets build only there). Published
versions are final: a fix ships as a new version.

Native tests run on the matching host (Apple Silicon for iOS simulator and
macOS, Linux for Linux); elsewhere those targets compile only.
