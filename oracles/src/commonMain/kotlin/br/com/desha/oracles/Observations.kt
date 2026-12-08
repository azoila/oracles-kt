package br.com.desha.oracles

/** One thing the driver saw at a named point of a run. */
public data class Observation(val checkpoint: String, val value: Any?)

/** Everything one run observed, in order. */
public typealias Trace = List<Observation>

/** The value last observed at [checkpoint], or null. */
public fun Trace.at(checkpoint: String): Any? = lastOrNull { it.checkpoint == checkpoint }?.value

/** Whether the run observed [checkpoint] at all. */
public fun Trace.saw(checkpoint: String): Boolean = any { it.checkpoint == checkpoint }

/** The check's answer for one run. */
public sealed interface Verdict {
    public data object Pass : Verdict

    public data class Fail(
        val law: String,
        val checkpoint: String,
        val observed: Any?,
        val expected: Any?,
        val message: String,
    ) : Verdict {
        override fun toString(): String = "$law at $checkpoint: $message\n  observed: $observed\n  expected: $expected"
    }
}

/** [Verdict.Pass], for checks written as `differs(…) ?: pass`. */
public val pass: Verdict = Verdict.Pass

/** A failure of [law] unless [observed] equals [expected]; null when they agree. */
public fun differs(checkpoint: String, law: String, observed: Any?, expected: Any?, message: String): Verdict.Fail? =
    if (observed == expected) null else Verdict.Fail(law, checkpoint, observed, expected, message)

/**
 * A check written as a list of comparisons; the first that disagrees is the verdict.
 *
 * ```
 * check = { plan, trace -> judge {
 *     differs("rows", "release", trace.at("rows"), model(plan), "a removed stop still holds someone")
 *     holds("count", "count", trace.at("count") == 3, "the count is off")
 * } }
 * ```
 */
public fun judge(block: Judge.() -> Unit): Verdict {
    val j = Judge()
    return try {
        j.block()
        Verdict.Pass
    } catch (stop: Judge.Stop) {
        stop.fail
    }
}

public class Judge internal constructor() {
    internal class Stop(val fail: Verdict.Fail) : Throwable()

    public fun differs(checkpoint: String, law: String, observed: Any?, expected: Any?, message: String) {
        br.com.desha.oracles.differs(checkpoint, law, observed, expected, message)?.let { throw Stop(it) }
    }

    public fun holds(checkpoint: String, law: String, condition: Boolean, message: String) {
        if (!condition) throw Stop(Verdict.Fail(law, checkpoint, false, true, message))
    }
}
