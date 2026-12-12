package br.com.zoila.oracles

import kotlin.random.Random

/**
 * Runs [play] over generated event histories: the small form, for oracles
 * that judge laws inline with [law] while they drive. [oracleProperty] is the
 * declared form, with observations, calibrations and reach.
 *
 * Each run gets a seed; [generate] draws the event list from it, and [play]
 * must be deterministic in (seed, events) — every other random choice comes
 * from the same seed. The seeds come in sets of [iterations]: one from each
 * fixed master seed ([DEFAULT_SEED], or the declaration's `fixedSeeds`), so
 * every run plays those same histories, then one from a random master. On a failure the event list is shrunk (whole chunks,
 * then single events removed while the same law still fails) and the error
 * names the seed, the minimal events and how to replay them.
 *
 * ORACLE_SEED=<n> replays one seed instead of generating. ORACLE_TALLY=1
 * runs every seed and reports the first (shrunk) failure of each law, with
 * how many histories broke each one — to see every law the code breaks.
 * ORACLE_FIXED_ONLY=1 skips the random set (the gap check sets it).
 */
public fun <K> forAllHistories(
    name: String,
    iterations: Int,
    generate: (Random) -> List<K>,
    play: (seed: Long, events: List<K>) -> Unit,
) {
    runHistories(name, iterations, generate, listOf(DEFAULT_SEED), play)
}

/**
 * [forAllHistories] for an oracle that [declares][OracleDeclaration] its
 * laws, owns and equivalent survivors: the declaration is validated first,
 * and under ORACLE_MANIFEST_DIR written as `<dir>/<id>.json` for the gap check
 * (ORACLE_MANIFEST_ONLY=1 then stops there, without playing anything).
 */
public fun <K> forAllHistories(
    name: String,
    iterations: Int,
    generate: (Random) -> List<K>,
    declaration: OracleDeclaration,
    play: (seed: Long, events: List<K>) -> Unit,
) {
    declaration.validate()
    if (writeManifestIfAsked(declaration.id, declaration::manifest)) return
    runHistories(name, iterations, generate, declaration.fixedSeeds, play)
}

@Suppress("LoopWithTooManyJumpStatements")
private fun <K> runHistories(
    name: String,
    iterations: Int,
    generate: (Random) -> List<K>,
    fixedSeeds: List<Long>,
    play: (seed: Long, events: List<K>) -> Unit,
) {
    val sets = seedSets(fixedSeeds, oracleIterations(iterations))
    val total = sets.sumOf { it.second.size }
    val tally = oracleEnv("ORACLE_TALLY") != null
    val firstByLaw = linkedMapOf<String?, String>()
    val counts = mutableMapOf<String?, Int>()
    for ((label, seeds) in sets) for (seed in seeds) {
        val events = generate(Random(seed))
        val failure = attempt { play(seed, events) } ?: continue
        val lawId = (failure as? LawViolation)?.law
        counts[lawId] = (counts[lawId] ?: 0) + 1
        if (tally && lawId in firstByLaw) continue
        val minimal = shrink(events) { candidate ->
            val again = attempt { play(seed, candidate) }
            again != null && (again as? LawViolation)?.law == lawId
        }
        val minimalFailure = attempt { play(seed, minimal) } ?: failure
        val report = buildString {
            appendLine("$name failed at seed $seed, $label (${events.size} events, shrunk to ${minimal.size}).")
            appendLine("Minimal events: $minimal")
            appendLine("Replay: ORACLE_SEED=$seed")
            append(minimalFailure.message)
        }
        if (!tally) throw AssertionError(report, minimalFailure)
        firstByLaw[lawId] = report
    }
    if (firstByLaw.isNotEmpty()) {
        throw AssertionError(
            buildString {
                appendLine(
                    "$name: ${counts.values.sum()} of $total histories failed — by law: " +
                        counts.entries.joinToString { "${it.key ?: "crash"} ${it.value}" },
                )
                firstByLaw.values.forEach { appendLine(); append(it) }
            },
        )
    }
}

private inline fun attempt(block: () -> Unit): Throwable? =
    try {
        block()
        null
    } catch (e: AssertionError) {
        e
    } catch (e: IllegalStateException) {
        e
    } catch (e: IllegalArgumentException) {
        e
    }
