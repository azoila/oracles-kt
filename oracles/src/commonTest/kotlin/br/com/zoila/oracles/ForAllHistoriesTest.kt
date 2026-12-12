package br.com.zoila.oracles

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

    private val declared = OracleDeclaration(
        id = "counter",
        laws = listOf(Law("C1", "The value is the sum of the steps since the last reset.", "test")),
        owns = listOf("src/commonMain/kotlin/Counter.kt#apply"),
        equivalent = listOf("Counter.kt | decs = 0 | a reset clears it anyway"),
    )

    @Test
    fun aDeclaredOracleStillFindsTheBug() {
        val e = assertFailsWith<AssertionError> {
            forAllHistories("counter", 500, { r -> ops.history(r, 5, 40) }, declared, ::play)
        }
        assertTrue("Minimal events: [Dec, Dec, Reset]" in e.message.orEmpty(), e.message)
    }

    @Test
    fun theDeclarationWritesTheSameManifestFormat() {
        val m = declared.manifest()
        assertTrue("\"form\": \"histories\"" in m, m)
        assertTrue("\"id\": \"counter\"" in m, m)
        assertTrue("\"statement\": \"The value is the sum of the steps since the last reset.\"" in m, m)
        assertTrue("\"src/commonMain/kotlin/Counter.kt#apply\"" in m, m)
        assertTrue("{\"file\": \"Counter.kt\", \"fragment\": \"decs = 0\", \"why\": \"a reset clears it anyway\"}" in m, m)
        assertTrue("\"runs\": null" in m, m)
    }

    @Test
    fun aBadDeclarationIsRefusedBeforeAnythingRuns() {
        var played = false
        val bad = OracleDeclaration("counter", laws = listOf(Law("C1", "a", "t"), Law("C1", "b", "t")), equivalent = listOf("no pipes"))
        val e = assertFailsWith<OracleDataError> {
            forAllHistories("counter", 10, { r -> ops.history(r, 1, 5) }, bad) { _, _ -> played = true }
        }
        val msg = e.message.orEmpty()
        assertTrue("law ids repeat" in msg && "equivalent entry must be" in msg, msg)
        assertTrue(!played)
    }

    @Test
    fun theFixedSeedsPlayTheSameHistoriesEveryRun() {
        fun seedsOf(declaration: OracleDeclaration?): List<Long> {
            val seen = mutableListOf<Long>()
            val gen = { r: Random -> ops.history(r, 1, 3) }
            if (declaration == null) {
                forAllHistories("seeds", 20, gen) { seed, _ -> seen += seed }
            } else {
                forAllHistories("seeds", 20, gen, declaration) { seed, _ -> seen += seed }
            }
            return seen
        }
        val a = seedsOf(null)
        val b = seedsOf(null)
        assertEquals(40, a.size, "one fixed set and one random set of 20")
        assertEquals(a.take(20), b.take(20), "the fixed set is the same every run")
        assertTrue(a.drop(20) != b.drop(20), "the random set is not")
        val two = seedsOf(OracleDeclaration("seeds", fixedSeeds = listOf(1L, 2L)))
        assertEquals(60, two.size, "two fixed sets and one random set")
        assertEquals(seedsOf(OracleDeclaration("seeds", fixedSeeds = listOf(1L, 2L))).take(40), two.take(40))
    }

    @Test
    fun withoutTheRandomSetEveryRunIsTheSame() {
        val a = seedSets(listOf(DEFAULT_SEED), 50, includeRandom = false)
        assertEquals(listOf("fixed seed $DEFAULT_SEED ($DEFAULT_SEED)"), a.map { it.first })
        assertEquals(a, seedSets(listOf(DEFAULT_SEED), 50, includeRandom = false))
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
