package br.com.zoila.oracles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The declared form checks itself on a counter: correct, buggy, and an oracle that lies about itself. */
class OraclePropertyTest {

    private enum class Op { Inc, Dec, Reset }

    private class Counter(val forgetsResetAfterTwoDecs: Boolean) {
        var value = 0
        private var decs = 0
        fun apply(op: Op) {
            when (op) {
                Op.Inc -> { value++; decs = 0 }
                Op.Dec -> { value--; decs++ }
                Op.Reset -> {
                    if (!forgetsResetAfterTwoDecs || decs < 2) value = 0
                    decs = 0
                }
            }
        }
    }

    // The model folds the steps after the last reset: a different algorithm from the counter's.
    private fun model(plan: List<Op>): Int =
        plan.takeLastWhile { it != Op.Reset }.sumOf { if (it == Op.Inc) 1 else -1 }

    private val ops = grammar(3 to Op.Inc, 3 to Op.Dec, 1 to Op.Reset)
    private val law = Law("C1", "The value is the sum of the steps since the last reset.", "test")

    private val twoDecsThenReset = Constructed("two decs then a reset", setOf("a reset after two decs"), listOf(Op.Dec, Op.Dec, Op.Reset))
    private val plain = Constructed("a few steps", setOf("no reset"), listOf(Op.Inc, Op.Inc, Op.Dec))

    private fun reach(plan: List<Op>): Set<String> = buildSet {
        if (Op.Reset !in plan) add("no reset")
        if (plan.windowed(3).any { it == listOf(Op.Dec, Op.Dec, Op.Reset) }) add("a reset after two decs")
    }

    private fun property(
        buggy: Boolean,
        calibrations: List<Calibration> = emptyList(),
        constructed: List<Constructed<List<Op>>> = listOf(twoDecsThenReset, plain),
        driverThrows: Boolean = false,
    ) = oracleProperty<List<Op>, List<Op>>(
        id = "counter",
        laws = listOf(law),
        histories = events(ops, 1, 40),
        resolve = { it },
        driver = { plan, run ->
            if (driverThrows && plan.size > 3) error("boom")
            val c = Counter(buggy)
            plan.forEach { run.note(it.name); c.apply(it) }
            run.observe("value", c.value)
        },
        check = { plan, trace -> differs("value", "C1", trace.at("value"), model(plan), "the value drifted from the steps") ?: pass },
        reached = ::reach,
        constructed = constructed,
        calibrations = calibrations,
        runs = 200,
    )

    private val offByOne = Calibration("the value is off by one", "C1", "a few steps") { trace ->
        trace.map { if (it.checkpoint == "value") it.copy(value = (it.value as Int) + 1) else it }
    }

    @Test
    fun aCorrectCounterPassesAndReportsReach() {
        val report = property(buggy = false, calibrations = listOf(offByOne)).verify()
        assertEquals(400, report.histories, "one fixed seed and one random seed, 200 histories each")
        assertTrue(report.reach.getValue("no reset") > 0)
    }

    @Test
    fun aPlantedBugFailsTheConstructedHistoryAndShrinksTheGeneratedOne() {
        val e = assertFailsWith<AssertionError> { property(buggy = true).verify() }
        val msg = e.message.orEmpty()
        assertTrue("constructed \"two decs then a reset\" broke C1" in msg, msg)
        assertTrue("history: [Dec, Dec, Reset] (shrunk" in msg, msg)
        assertTrue("Replay: ORACLE_SEED=" in msg, msg)
    }

    @Test
    fun aCalibrationTheCheckCannotSeeFails() {
        val blind = Calibration("a corruption that changes nothing", "C1", "a few steps") { it }
        val e = assertFailsWith<AssertionError> { property(buggy = false, calibrations = listOf(blind)).verify() }
        assertTrue("the check did not see the corruption" in e.message.orEmpty(), e.message)
    }

    @Test
    fun aCalibrationOnAHistoryThatAlreadyFailsProvesNothing() {
        val cal = Calibration("off by one on the incident", "C1", "two decs then a reset") { it }
        val e = assertFailsWith<AssertionError> { property(buggy = true, calibrations = listOf(cal)).verify() }
        assertTrue("already fails on the real code" in e.message.orEmpty(), e.message)
    }

    @Test
    fun aConstructedHistoryThatDoesNotEnterItsStateIsRefused() {
        val liar = Constructed("says reset, has none", setOf("a reset after two decs"), listOf(Op.Inc))
        val e = assertFailsWith<OracleDataError> { property(buggy = false, constructed = listOf(liar, plain)).verify() }
        assertTrue("says it enters [a reset after two decs]" in e.message.orEmpty(), e.message)
    }

    @Test
    fun aCrashInTheDriverIsAFailureNotAnEscape() {
        val e = assertFailsWith<AssertionError> { property(buggy = false, driverThrows = true).verify() }
        val msg = e.message.orEmpty()
        assertTrue("broke crash" in msg, msg)
        assertTrue("history: [" in msg && "] (shrunk" in msg, msg)
    }

    @Test
    fun replayJudgesOneHistory() {
        assertIs<Verdict.Fail>(property(buggy = true).replay(listOf(Op.Dec, Op.Dec, Op.Reset)))
        assertEquals(Verdict.Pass, property(buggy = false).replay(listOf(Op.Dec, Op.Dec, Op.Reset)))
    }

    @Test
    fun judgeReturnsTheFirstDisagreement() {
        val v = judge {
            differs("a", "L1", 1, 1, "same")
            holds("b", "L2", false, "b is false")
            differs("c", "L3", 1, 2, "never reached")
        }
        assertEquals("L2", (v as Verdict.Fail).law)
        assertEquals(Verdict.Pass, judge { holds("a", "L1", true, "fine") })
    }
}
