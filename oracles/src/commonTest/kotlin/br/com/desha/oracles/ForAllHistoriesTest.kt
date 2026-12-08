package br.com.desha.oracles

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The small form checks itself: a planted bug is found, shrunk and named. */
class ForAllHistoriesTest {

    private enum class Op { Inc, Dec, Reset }

    /** A counter that forgets a Reset after two Decs in a row: the planted bug. */
    private class BuggyCounter {
        var value = 0
        private var decs = 0
        fun apply(op: Op) {
            when (op) {
                Op.Inc -> { value++; decs = 0 }
                Op.Dec -> { value--; decs++ }
                Op.Reset -> {
                    if (decs < 2) value = 0
                    decs = 0
                }
            }
        }
    }

    private val ops = grammar(3 to Op.Inc, 3 to Op.Dec, 1 to Op.Reset)

    private fun play(seed: Long, events: List<Op>) {
        val h = History(seed, "counter")
        val impl = BuggyCounter()
        var model = 0
        for (op in events) {
            h.note(op.name)
            impl.apply(op)
            model = when (op) { Op.Inc -> model + 1; Op.Dec -> model - 1; Op.Reset -> 0 }
            law("C1", h, impl.value == model) { "value ${impl.value}, model $model" }
        }
    }

    @Test
    fun aPlantedBugIsFoundAndShrunkToItsCause() {
        val e = assertFailsWith<AssertionError> {
            forAllHistories("counter", 500, { r -> ops.history(r, 5, 40) }, ::play)
        }
        val msg = e.message.orEmpty()
        assertTrue("Minimal events: [Dec, Dec, Reset]" in msg, msg)
        assertTrue("C1:" in msg, msg)
        assertTrue("Replay: ORACLE_SEED=" in msg, msg)
    }

    @Test
    fun shrinkKeepsOnlyWhatTheFailureNeeds() {
        val events = (1..50).toList()
        val minimal = shrink(events) { 7 in it && 31 in it }
        assertEquals(listOf(7, 31), minimal)
    }

    @Test
    fun grammarRespectsItsWeights() {
        val g = grammar(9 to "a", 1 to "b")
        val r = Random(1)
        val n = List(10_000) { g.pick(r) }.count { it == "b" }
        assertTrue(n in 800..1200, "b drawn $n times")
    }
}
