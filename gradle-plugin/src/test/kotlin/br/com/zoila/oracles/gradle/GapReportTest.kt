package br.com.zoila.oracles.gradle

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The report logic, ported from gap-check/gaps.py: same classes, same ownership, same summary. */
class GapReportTest {

    @Test
    fun classesInListsTheFileFacadeAndEveryDeclaration() {
        val src = "package a.b\n\nclass Seats(val n: Int)\nprivate data class State(val x: Int)\nsealed interface Step\nfun top() = 1\n"
        val (pkg, names) = classesIn(src, "Seats.kt")
        assertEquals("a.b", pkg)
        assertEquals(listOf("a.b.SeatsKt*", "a.b.Seats*", "a.b.State*", "a.b.Step*"), names)
    }

    @Test
    fun moduleOfReadsThePathBeforeSrc() {
        assertEquals("core/navigation", moduleOf("core/navigation/src/commonMain/kotlin/X.kt"))
        assertEquals("", moduleOf("src/commonMain/kotlin/X.kt"))
        assertFailsWith<GapCheckException> { moduleOf("README.md") }
    }

    @Test
    fun ownedEntryMatchesAWholeFileOrOneFunction() {
        val owned = listOf(
            Owned("a.b", "Seats.kt", null, "app/src/commonMain/kotlin/a/b/Seats.kt"),
            Owned("a.b", "Rules.kt", "isContinuing", "app/src/commonMain/kotlin/a/b/Rules.kt"),
        )
        assertEquals("app/src/commonMain/kotlin/a/b/Seats.kt" to "book", ownedEntry(owned, "a.b.Seats", "Seats.kt", "book"))
        assertEquals("app/src/commonMain/kotlin/a/b/Seats.kt" to "cancel", ownedEntry(owned, "a.b.Seats", "Seats.kt", "cancel\$lambda\$0"))
        assertEquals("app/src/commonMain/kotlin/a/b/Rules.kt" to "isContinuing", ownedEntry(owned, "a.b.RulesKt", "Rules.kt", "isContinuing"))
        assertNull(ownedEntry(owned, "a.b.RulesKt", "Rules.kt", "other"))
        assertNull(ownedEntry(owned, "a.c.Seats", "Seats.kt", "book"))
    }

    @Test
    fun summaryCountsKindsAndAcceptsEquivalents() {
        val root = createTempDirectory("gaps").toFile()
        val path = "app/src/commonMain/kotlin/a/b/Seats.kt"
        File(root, path).apply { parentFile.mkdirs() }.writeText(
            "package a.b\nclass Seats {\n  fun book(x: Int?) = x?.let { it > 0 } ?: false\n  fun cancel() = 1 <= 2\n  fun free() = 3\n  suspend fun save() = store.put(1)\n}\n",
        )
        val report = File(root, "report").apply { mkdirs() }
        fun mutation(status: String, method: String, line: Int, mutator: String, description: String) =
            """<mutation detected="${status == "KILLED"}" status="$status"><sourceFile>Seats.kt</sourceFile><mutatedClass>a.b.Seats</mutatedClass>""" +
                """<mutatedMethod>$method</mutatedMethod><lineNumber>$line</lineNumber><mutator>org.pitest.$mutator</mutator><description>$description</description></mutation>"""
        File(report, "mutations.xml").writeText(
            "<mutations>" +
                mutation("KILLED", "book", 3, "MathMutator", "math") +
                mutation("SURVIVED", "book", 3, "RemoveConditionalMutator_EQUAL_ELSE", "removed conditional") +
                mutation("SURVIVED", "cancel", 4, "ConditionalsBoundaryMutator", "changed conditional boundary") +
                mutation("NO_COVERAGE", "cancel", 4, "MathMutator", "never reached") +
                mutation("KILLED", "free", 5, "PrimitiveReturnsMutator", "returned 0") +
                // Kotlin plumbing: a suspend point, the state machine, an inlined body past the end.
                mutation("SURVIVED", "save", 6, "RemoveConditionalMutator_EQUAL_IF", "removed conditional - replaced equality check with true") +
                mutation("SURVIVED", "save", 6, "NonVoidMethodCallMutator", "removed call to kotlin/ResultKt::throwOnFailure") +
                mutation("SURVIVED", "save", 412, "VoidMethodCallMutator", "removed call to co/touchlab/kermit/BaseLogger::processLog") +
                mutation("NO_COVERAGE", "save", 413, "VoidMethodCallMutator", "inlined, never reached") +
                "</mutations>",
        )
        val head = summarize(report, root, listOf(Owned("a.b", "Seats.kt", null, path)), listOf(Equivalent("Seats.kt", "1 <= 2", "a boundary nobody reaches")), "SeatsOracle")
        val summary = File(report, "summary.md").readText()
        assertTrue("| cancel | 0 | 0 | 1 | 0 | 0 | 1 |" in summary, summary)
        assertTrue("| book | 1 | 0 | 0 | 1 | 0 | 0 |" in summary, summary)
        assertTrue("| save | 0 | 0 | 0 | 0 | 4 | 0 |" in summary, summary)
        assertTrue("| *1 more, all killed* | 1 | 0 | 0 | 0 | 0 | 0 |" in summary, summary)
        assertTrue("9 owned mutants; 1 need a look (survived or not reached)." in summary, summary)
        assertTrue("**compiler-generated (likely equivalent)** — removed call to kotlin/ResultKt::throwOnFailure" in summary, summary)
        assertTrue("**accepted** — changed conditional boundary — accepted: a boundary nobody reaches" in summary, summary)
        assertTrue("**null branch (likely equivalent)** — removed conditional" in summary, summary)
        assertTrue(head.endsWith("| *1 more, all killed* | 1 | 0 | 0 | 0 | 0 | 0 |\n\n9 owned mutants; 1 need a look (survived or not reached)."), head)
    }

    @Test
    fun noManifestSaysHowToDeclareOne() {
        val e = assertFailsWith<GapCheckException> { readManifests(createTempDirectory("m").toFile(), "a.FooOracle") }
        assertTrue("OracleDeclaration" in e.message.orEmpty(), e.message)
    }
}
