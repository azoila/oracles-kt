package br.com.zoila.oracles

import kotlin.random.Random

/** How histories are drawn, and how a failing one is made smaller. */
public class Histories<H>(
    public val generate: (Random) -> H,
    public val shrink: (H) -> Sequence<H> = { emptySequence() },
)

/** Event-list histories from a [Grammar], shrunk by dropping events. */
public fun <K> events(grammar: Grammar<K>, min: Int, max: Int): Histories<List<K>> =
    Histories({ grammar.history(it, min, max) }, { listShrinks(it) })

/**
 * A hand-built history, usually the one a real incident showed. It names the
 * states it [enters]; the property refuses to run if `reached` disagrees, so
 * a calibration never rests on a history that no longer means what it says.
 */
public class Constructed<H>(
    public val name: String,
    public val enters: Set<String>,
    public val history: H,
)

/**
 * Proof that the check can see a bug: [corrupt] rewrites what the driver
 * observed on the constructed history [history] the way the bug would, and
 * the check must then fail with [law].
 */
public class Calibration(
    public val name: String,
    public val law: String,
    public val history: String,
    public val corrupt: (Trace) -> Trace,
)

/** What a driver gets for one run: its seeded randomness, the trace it writes, the notes a failure quotes. */
public class OracleRun internal constructor(public val seed: Long, context: String) {
    public val random: Random = Random(seed)
    public val history: History = History(seed, context)
    internal val observations = mutableListOf<Observation>()

    public fun observe(checkpoint: String, value: Any?) {
        observations += Observation(checkpoint, value)
    }

    public fun note(event: String) {
        history.note(event)
    }
}

/** What [OracleProperty.verify] found besides failures: how often each state was reached. */
public class OracleReport(
    public val id: String,
    public val histories: Int,
    public val reach: Map<String, Int>,
)

/** The law id a driver crash is reported under. */
public const val CRASH: String = "crash"

/** The fixed seed every property runs unless told otherwise. */
public const val DEFAULT_SEED: Long = 20261208L

/**
 * An oracle, declared: laws, histories, a driver that runs the real code and
 * records what it saw, and a check that judges the record against a model.
 *
 * ```
 * private val property = oracleProperty(
 *     id = "counter",
 *     laws = listOf(Law("C1", "The value is the sum of the steps since the last reset.", "spec 2026-12-08")),
 *     histories = events(ops, 1, 40),
 *     resolve = { it },
 *     driver = { plan, run -> val c = Counter(); plan.forEach { c.apply(it) }; run.observe("value", c.value) },
 *     check = { plan, trace -> differs("value", "C1", trace.at("value"), model(plan), "value drifted") ?: pass },
 *     owns = listOf("src/commonMain/kotlin/…/Counter.kt"),
 * )
 * @Test fun counter() = property.verify()
 * ```
 *
 * One run: [resolve] turns a drawn history into the plan both sides read, the
 * driver plays the plan against the real code (throwing a [LawViolation] ends
 * the run as that law's failure; any other throw is a [CRASH]), and [check]
 * judges the trace. [verify] runs, in order: validation, the constructed
 * histories, generated histories under each fixed seed and one random seed,
 * and the calibrations. A failing generated history is shrunk while the same
 * law still fails.
 *
 * Environment: ORACLE_SEED=<n> replays one generated history;
 * ORACLE_CONSTRUCTED=<name> runs only that constructed history;
 * ORACLE_RUNS_MULTIPLIER=<k> draws k times more; ORACLE_TALLY=1 keeps going
 * after a failure to count every law the code breaks.
 * ORACLE_MANIFEST_DIR=<dir> makes [verify] first write the declaration to
 * `<dir>/<id>.json` (see [manifest]); ORACLE_MANIFEST_ONLY=1 then stops there,
 * without running anything.
 */
public class OracleProperty<H, P> internal constructor(
    public val id: String,
    public val laws: List<Law>,
    private val histories: Histories<H>,
    private val resolve: (H) -> P,
    private val driver: (P, OracleRun) -> Unit,
    private val check: (P, Trace) -> Verdict,
    private val reached: (P) -> Set<String>,
    public val constructed: List<Constructed<H>>,
    public val states: Set<String>,
    public val calibrations: List<Calibration>,
    /** Production code the gap check may mutate: `path/to/File.kt`, or `path/to/File.kt#function`. */
    public val owns: List<String>,
    /** Gap-check survivors judged equivalent: `"File.kt | code fragment | why"`. */
    public val equivalent: List<String>,
    private val runs: Int,
    private val fixedSeeds: List<Long>,
    private val describe: (H) -> String,
) {
    private class Outcome(val trace: Trace, val verdict: Verdict)

    private class Failure(val law: String, val report: String)

    private fun play(history: H, seed: Long): Outcome {
        val plan = resolve(history)
        val run = OracleRun(seed, id)
        val thrown: Verdict.Fail? = try {
            driver(plan, run)
            null
        } catch (v: LawViolation) {
            Verdict.Fail(v.law, "driver", null, null, v.message.orEmpty())
        } catch (e: OracleDataError) {
            throw e
        } catch (e: Exception) {
            Verdict.Fail(CRASH, "driver", e.toString(), null, "the driver threw: ${e.message} — ${run.history.describe()}")
        }
        val trace = run.observations.toList()
        return Outcome(trace, thrown ?: check(plan, trace))
    }

    private val lawIds get() = laws.map { it.id }.toSet()

    /** Refuses an oracle that contradicts itself; throws [OracleDataError]. */
    public fun validate() {
        val problems = mutableListOf<String>()
        problems += lawProblems(laws)
        val names = constructed.map { it.name }
        if (names.size != names.toSet().size) problems += "constructed history names repeat: $names"
        for (c in constructed) {
            val got = reached(resolve(c.history))
            val missing = c.enters - got
            if (missing.isNotEmpty()) problems += "constructed \"${c.name}\" says it enters $missing, but reached gives $got"
            val unknown = c.enters - states
            if (unknown.isNotEmpty()) problems += "constructed \"${c.name}\" enters undeclared states $unknown"
        }
        val entered = constructed.flatMapTo(mutableSetOf()) { it.enters }
        val orphan = states - entered
        if (orphan.isNotEmpty()) problems += "declared states no constructed history enters: $orphan"
        for (cal in calibrations) {
            if (cal.law !in lawIds) problems += "calibration \"${cal.name}\" names unknown law ${cal.law}"
            if (cal.history !in names) problems += "calibration \"${cal.name}\" names unknown constructed history \"${cal.history}\""
        }
        problems += equivalentProblems(equivalent)
        if (problems.isNotEmpty()) throw OracleDataError("$id: the oracle is inconsistent:\n- " + problems.joinToString("\n- "))
    }

    /** Runs every phase and throws one [AssertionError] listing each law the code broke. */
    public fun verify(): OracleReport {
        validate()
        if (writeManifestIfAsked(id, ::manifest)) return OracleReport(id, 0, states.associateWith { 0 })
        val failures = mutableListOf<Failure>()
        failures += constructedFailures()
        val (report, generated) = generatedFailures()
        failures += generated
        failures += calibrationFailures()
        if (failures.isNotEmpty()) {
            throw AssertionError(
                "$id: ${failures.size} failure(s) — " + failures.groupingBy { it.law }.eachCount().entries.joinToString { "${it.key} ${it.value}" } +
                    "\n\n" + failures.joinToString("\n\n") { it.report },
            )
        }
        return report
    }

    /**
     * The declaration as JSON — id, laws, states, constructed histories,
     * calibrations, owns, equivalent, runs, seeds — for tools that read the
     * oracle without parsing its source. Validates first, so a manifest
     * always describes a consistent oracle.
     */
    public fun manifest(): String =
        validate().let { manifestJson("property", id, laws, states, constructed, calibrations, owns, equivalent, runs, fixedSeeds) }

    /** Replays one history under one seed, as a pinned regression test does. */
    public fun replay(history: H, seed: Long = fixedSeeds.firstOrNull() ?: DEFAULT_SEED): Verdict = play(history, seed).verdict

    private fun constructedFailures(): List<Failure> {
        val only = oracleEnv("ORACLE_CONSTRUCTED")
        val seed = fixedSeeds.firstOrNull() ?: DEFAULT_SEED
        return constructed.filter { only == null || it.name == only }.mapNotNull { c ->
            val v = play(c.history, seed).verdict as? Verdict.Fail ?: return@mapNotNull null
            Failure(
                v.law,
                "constructed \"${c.name}\" broke ${lawLine(v.law)}\n$v\nhistory: ${describe(c.history)}\nReplay: ORACLE_CONSTRUCTED=\"${c.name}\"",
            )
        }
    }

    private fun generatedFailures(): Pair<OracleReport, List<Failure>> {
        val reach = states.associateWithTo(linkedMapOf()) { 0 }
        val failures = mutableListOf<Failure>()
        val tally = oracleEnv("ORACLE_TALLY") != null
        val pinned = oracleEnv("ORACLE_SEED")?.toLongOrNull()
        if (oracleEnv("ORACLE_CONSTRUCTED") != null) return OracleReport(id, 0, reach) to failures
        val sets: List<Pair<String, List<Long>>> = if (pinned != null) {
            listOf("pinned" to listOf(pinned))
        } else {
            val masters = fixedSeeds.map { "fixed seed $it" to it } + ("random seed" to Random.nextLong())
            masters.map { (label, master) ->
                val r = Random(master)
                "$label ($master)" to List(oracleIterations(runs)) { r.nextLong() }
            }
        }
        var total = 0
        val seenLaws = mutableSetOf<String>()
        for ((label, seeds) in sets) {
            val counted = states.associateWithTo(linkedMapOf()) { 0 }
            for (seed in seeds) {
                val h = histories.generate(Random(seed))
                total++
                reached(resolve(h)).forEach { s -> if (s in counted) counted[s] = counted.getValue(s) + 1 }
                val v = play(h, seed).verdict as? Verdict.Fail ?: continue
                if (tally && v.law in seenLaws) continue
                seenLaws += v.law
                val (minimal, steps) = shrinkFailing(h, seed, v.law)
                val mv = play(minimal, seed).verdict as? Verdict.Fail ?: v
                failures += Failure(
                    v.law,
                    "$label: generated history broke ${lawLine(v.law)}\n$mv\n" +
                        "history: ${describe(minimal)} (shrunk in $steps step(s))\nReplay: ORACLE_SEED=$seed",
                )
                if (!tally) break
            }
            println("$id $label reach $counted")
            counted.forEach { (s, n) -> reach[s] = reach.getValue(s) + n }
        }
        return OracleReport(id, total, reach) to failures
    }

    private fun shrinkFailing(start: H, seed: Long, law: String, budget: Int = 1_000): Pair<H, Int> {
        var current = start
        var steps = 0
        var tries = 0
        var progressed = true
        while (progressed && tries < budget) {
            progressed = false
            for (candidate in histories.shrink(current)) {
                if (++tries > budget) break
                val v = runCatching { play(candidate, seed).verdict }.getOrNull()
                if (v is Verdict.Fail && v.law == law) {
                    current = candidate
                    steps++
                    progressed = true
                    break
                }
            }
        }
        return current to steps
    }

    private fun calibrationFailures(): List<Failure> {
        if (oracleEnv("ORACLE_SEED") != null || oracleEnv("ORACLE_CONSTRUCTED") != null) return emptyList()
        val seed = fixedSeeds.firstOrNull() ?: DEFAULT_SEED
        return calibrations.mapNotNull { cal ->
            val c = constructed.first { it.name == cal.history }
            val real = play(c.history, seed)
            if (real.verdict is Verdict.Fail) {
                return@mapNotNull Failure(cal.law, "calibration \"${cal.name}\": its history already fails on the real code, so it proves nothing")
            }
            when (val v = check(resolve(c.history), cal.corrupt(real.trace))) {
                is Verdict.Pass -> Failure(cal.law, "calibration \"${cal.name}\": the check did not see the corruption — ${lawLine(cal.law)} would miss this bug")
                is Verdict.Fail -> if (v.law == cal.law) null else Failure(cal.law, "calibration \"${cal.name}\": seen as ${v.law}, expected ${cal.law}\n$v")
            }
        }
    }

    private fun lawLine(lawId: String): String =
        laws.firstOrNull { it.id == lawId }?.let { "${it.id} (${it.statement})" } ?: lawId
}

/** Declares an oracle; see [OracleProperty]. Call [OracleProperty.verify] from a test. */
public fun <H, P> oracleProperty(
    id: String,
    laws: List<Law>,
    histories: Histories<H>,
    resolve: (H) -> P,
    driver: (P, OracleRun) -> Unit,
    check: (P, Trace) -> Verdict,
    reached: (P) -> Set<String> = { emptySet() },
    constructed: List<Constructed<H>> = emptyList(),
    states: Set<String> = constructed.flatMapTo(linkedSetOf()) { it.enters },
    calibrations: List<Calibration> = emptyList(),
    owns: List<String> = emptyList(),
    equivalent: List<String> = emptyList(),
    runs: Int = 100,
    fixedSeeds: List<Long> = listOf(DEFAULT_SEED),
    describe: (H) -> String = { it.toString() },
): OracleProperty<H, P> = OracleProperty(
    id, laws, histories, resolve, driver, check, reached, constructed, states, calibrations, owns, equivalent, runs, fixedSeeds, describe,
)

