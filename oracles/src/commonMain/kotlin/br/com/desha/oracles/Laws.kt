package br.com.desha.oracles

/**
 * A promise the feature makes, written as data so a report can quote it.
 *
 * [statement] is the promise in plain words; [authority] says who decided it
 * and when (a product decision, an incident, a spec); [limits] says what the
 * oracle does not generate, so a pass is never read as more than it is.
 */
public data class Law(
    val id: String,
    val statement: String,
    val authority: String,
    val limits: String? = null,
)

/**
 * What happened so far in one generated run, for the failure message: the
 * seed, the fixed context (which line, which options) and the latest events.
 */
public class History(public val seed: Long, public val context: String) {
    private val events = mutableListOf<String>()

    public fun note(event: String) {
        events += event
    }

    public val size: Int get() = events.size

    public fun describe(last: Int = 8): String = "[seed=$seed $context] after ${events.takeLast(last)}"
}

/** A law the implementation broke, named so a report can group by it. */
public open class LawViolation(public val law: String, message: String) : AssertionError(message)

/** Throws a [LawViolation] naming [law] and [history] unless [holds]. */
public inline fun law(law: String, history: History, holds: Boolean, detail: () -> String) {
    if (!holds) throw LawViolation(law, "$law: ${detail()} — ${history.describe()}")
}

/** The oracle itself is wrong: a constructed history that does not reach its states, an unknown law… */
public class OracleDataError(message: String) : IllegalStateException(message)
