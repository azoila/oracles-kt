package br.com.zoila.oracles

import kotlin.random.Random

/** Reads an environment variable where the platform has them. */
public expect fun oracleEnv(name: String): String?

/** How many histories a property runs: [base] × ORACLE_RUNS_MULTIPLIER. */
public fun oracleIterations(base: Int): Int =
    base * (oracleEnv("ORACLE_RUNS_MULTIPLIER")?.toIntOrNull()?.coerceAtLeast(1) ?: 1)

/**
 * The seeds a run plays, in labelled sets: ORACLE_SEED=<n> pins one;
 * otherwise each of [fixedSeeds] is the master of [perSet] history seeds,
 * and one random master adds [perSet] more unless [includeRandom] is false
 * (ORACLE_FIXED_ONLY=1: the gap check needs the same histories every run).
 */
internal fun seedSets(
    fixedSeeds: List<Long>,
    perSet: Int,
    includeRandom: Boolean = oracleEnv("ORACLE_FIXED_ONLY") == null,
): List<Pair<String, List<Long>>> {
    oracleEnv("ORACLE_SEED")?.toLongOrNull()?.let { return listOf("pinned" to listOf(it)) }
    val masters = fixedSeeds.map { "fixed seed $it" to it } +
        (if (includeRandom) listOf("random seed" to Random.nextLong()) else emptyList())
    return masters.map { (label, master) ->
        val r = Random(master)
        "$label ($master)" to List(perSet) { r.nextLong() }
    }
}
