package br.com.zoila.oracles

/** Reads an environment variable where the platform has them. */
public expect fun oracleEnv(name: String): String?

/** How many histories a property runs: [base] × ORACLE_RUNS_MULTIPLIER. */
public fun oracleIterations(base: Int): Int =
    base * (oracleEnv("ORACLE_RUNS_MULTIPLIER")?.toIntOrNull()?.coerceAtLeast(1) ?: 1)
