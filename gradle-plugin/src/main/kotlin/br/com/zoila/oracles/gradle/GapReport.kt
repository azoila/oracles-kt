package br.com.zoila.oracles.gradle

import groovy.json.JsonSlurper
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.GradleException
import org.w3c.dom.Element

/** The manifest format this plugin reads; see the kit's `MANIFEST_VERSION`. */
internal const val MANIFEST_VERSION: Int = 1

/** A survivor judged equivalent: in [file], on a line containing [fragment], because [why]. */
internal data class Equivalent(val file: String, val fragment: String, val why: String)

/** What the oracles under test declared, merged across their manifests. */
internal data class Declared(val ids: List<String>, val owns: List<String>, val equivalent: List<Equivalent>)

/** One `owns` entry: a whole file, or one function in it ([function] non-null). */
internal data class Owned(val pkg: String, val fileName: String, val function: String?, val path: String)

private val DECL = Regex(
    """^(?:(?:public|internal|private|data|sealed|abstract|open|enum|value|inline|fun)\s+)*(?:class|object|interface)\s+(\w+)""",
    RegexOption.MULTILINE,
)
private val PACKAGE = Regex("""^package\s+([\w.]+)""", RegexOption.MULTILINE)
private val NULL_BRANCH = Regex("""!!|\?\.|\?:|== null|!= null|\.let\b""")

/** Anything in a source line that compiles to a branch; a mutated conditional on a line with none, the compiler wrote. */
private val CONDITION = Regex(
    """\b(if|when|while|for|is|in|as\?|takeIf|takeUnless|require|check|filter\w*|any|all|none|first\w*|last\w*|find\w*|count|contains\w*|is\w*Empty|isNullOr\w*)\b|==|!=|<|>|\?|!|&&|\|\|""",
)

/**
 * Kotlin plumbing, not the code as written: a line past the end of the file (an inline
 * function's body, from a library or the stdlib), the coroutine state machine's
 * `throwOnFailure`, a null returned where a Unit function ends, or a conditional on a line
 * with no condition in it (a suspend point, an inlined `onFailure`).
 */
internal fun compilerGenerated(line: Int, fileLines: Int, code: String, mutator: String, description: String): Boolean = when {
    line > fileLines -> true
    "ResultKt::throwOnFailure" in description -> true
    mutator == "NullReturnValsMutator" && (code == "}" || code == "return" || code.startsWith("return@")) -> true
    "Conditional" in mutator && code.isNotEmpty() && !CONDITION.containsMatchIn(code.replace("->", "")) -> true
    else -> false
}

/** Reads every `*.json` manifest in [dir]; fails on none, or on a format this plugin does not know. */
internal fun readManifests(dir: File, oracle: String): Declared {
    val files = dir.listFiles { f -> f.name.endsWith(".json") }?.sortedBy { it.name }.orEmpty()
    if (files.isEmpty()) {
        throw GapCheckException(
            "$oracle wrote no manifest. Declare it with oracleProperty(…) or pass an OracleDeclaration to " +
                "forAllHistories (oracles-kt 0.2.0 or later), and list what it owns there.",
        )
    }
    val ids = mutableListOf<String>()
    val owns = mutableListOf<String>()
    val equivalent = mutableListOf<Equivalent>()
    for (f in files) {
        @Suppress("UNCHECKED_CAST")
        val m = JsonSlurper().parse(f) as Map<String, Any?>
        val version = (m["manifestVersion"] as? Number)?.toInt()
        if (version != MANIFEST_VERSION) {
            throw GapCheckException("${f.name}: manifest version $version, this plugin reads $MANIFEST_VERSION — use the plugin and the kit of the same release")
        }
        ids += m["id"] as String
        @Suppress("UNCHECKED_CAST")
        (m["owns"] as List<String>).forEach { if (it !in owns) owns += it }
        @Suppress("UNCHECKED_CAST")
        (m["equivalent"] as List<Map<String, String>>).forEach { equivalent += Equivalent(it.getValue("file"), it.getValue("fragment"), it.getValue("why")) }
    }
    return Declared(ids, owns, equivalent)
}

/** The module of a source path: everything before `/src/` (empty for the root project). */
internal fun moduleOf(path: String): String {
    if ("/src/" !in path && !path.startsWith("src/")) throw GapCheckException("not a source path: $path")
    return if (path.startsWith("src/")) "" else path.substringBefore("/src/")
}

/** The package of [source] and the class patterns Pitest needs for the file [fileName]. */
internal fun classesIn(source: String, fileName: String): Pair<String, List<String>> {
    val pkg = PACKAGE.find(source)?.groupValues?.get(1) ?: throw GapCheckException("$fileName has no package")
    val base = fileName.removeSuffix(".kt")
    return pkg to (listOf("$pkg.${base}Kt*") + DECL.findAll(source).map { "$pkg.${it.groupValues[1]}*" })
}

/** Which owned entry a mutation in [mutatedClass] / [sourceFile] / [method] belongs to: (path, function label). */
internal fun ownedEntry(owned: List<Owned>, mutatedClass: String, sourceFile: String, method: String): Pair<String, String>? {
    val pkg = mutatedClass.substringBeforeLast(".")
    for (o in owned) {
        if (o.pkg != pkg || o.fileName != sourceFile) continue
        if (o.function == null) return o.path to method.substringBefore("$")
        val name = o.function.substringAfterLast(".")
        if (method == name || method.startsWith("$name$")) return o.path to o.function
    }
    return null
}

private const val NULL_BRANCH_KIND = "null branch (likely equivalent)"
private const val GENERATED_KIND = "compiler-generated (likely equivalent)"
private val KINDS = listOf("killed", "survived", "no coverage", NULL_BRANCH_KIND, GENERATED_KIND, "accepted")

private data class Gap(val line: Int, val kind: String, val description: String, val text: String, val path: String)

/**
 * Reads Pitest's `mutations.xml` in [reportDir] and writes `summary.md` beside it: per owned
 * function, mutants killed, survived, not reached, on a Kotlin null branch, compiler-generated
 * (Kotlin plumbing: see [compilerGenerated]), or accepted.
 * Returns the summary's head (the table and totals), for the console.
 */
internal fun summarize(reportDir: File, root: File, owned: List<Owned>, equivalent: List<Equivalent>, title: String): String {
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(reportDir, "mutations.xml"))
    val lines = mutableMapOf<String, List<String>>()
    fun linesOf(path: String) = lines.getOrPut(path) { File(root, path).readLines() }
    fun lineOf(path: String, n: Int): String {
        val ls = linesOf(path)
        return if (n in 1..ls.size) ls[n - 1].trim() else ""
    }

    val counts = linkedMapOf<String, MutableMap<String, Int>>()
    val gaps = mutableMapOf<String, MutableList<Gap>>()
    val mutations = doc.getElementsByTagName("mutation")
    for (i in 0 until mutations.length) {
        val m = mutations.item(i) as Element
        fun text(tag: String) = m.getElementsByTagName(tag).item(0)?.textContent.orEmpty()
        val (path, fn) = ownedEntry(owned, text("mutatedClass"), text("sourceFile"), text("mutatedMethod")) ?: continue
        val count = counts.getOrPut(fn) { mutableMapOf() }
        val status = m.getAttribute("status")
        if (status in setOf("KILLED", "TIMED_OUT", "MEMORY_ERROR")) {
            count.merge("killed", 1, Int::plus)
            continue
        }
        val line = text("lineNumber").toInt()
        val code = lineOf(path, line)
        val mutator = text("mutator").substringAfterLast(".")
        var kind = if (status == "NO_COVERAGE") "no coverage" else "survived"
        val why = equivalent.firstOrNull { it.file == File(path).name && it.fragment in code }?.why
        var description = text("description")
        if (kind == "survived" && why != null) {
            kind = "accepted"
            description += " — accepted: $why"
        } else if (kind == "survived" && "Conditional" in mutator && NULL_BRANCH.containsMatchIn(code)) {
            kind = NULL_BRANCH_KIND
        } else if (compilerGenerated(line, linesOf(path).size, code, mutator, description)) {
            // Not reached counts too: a suspend function's direct return never runs when it always suspends.
            kind = GENERATED_KIND
        }
        count.merge(kind, 1, Int::plus)
        gaps.getOrPut(fn) { mutableListOf() } += Gap(line, kind, description, code, path)
    }

    fun n(fn: String, kind: String) = counts.getValue(fn)[kind] ?: 0
    val clean = counts.keys.filter { counts.getValue(it).keys == setOf("killed") }.sorted()
    val out = mutableListOf("# Oracle gaps — $title", "", "| function | " + KINDS.joinToString(" | ") + " |", "|---|" + "---|".repeat(KINDS.size))
    for (fn in counts.keys.filter { it !in clean }.sortedBy { -(n(it, "survived") + n(it, "no coverage")) }) {
        out += "| $fn | " + KINDS.joinToString(" | ") { n(fn, it).toString() } + " |"
    }
    if (clean.isNotEmpty()) out += "| *${clean.size} more, all killed* | ${clean.sumOf { n(it, "killed") }} |" + " 0 |".repeat(KINDS.size - 1)
    val total = counts.values.sumOf { it.values.sum() }
    val real = counts.keys.sumOf { n(it, "survived") + n(it, "no coverage") }
    val totals = "$total owned mutants; $real need a look (survived or not reached)."
    out += listOf("", totals, "")
    for (fn in gaps.keys.sorted()) {
        out += "## $fn"
        for (g in gaps.getValue(fn).sortedWith(compareBy({ it.kind != "survived" }, { it.line }))) {
            out += "- `${g.path}:${g.line}` **${g.kind}** — ${g.description}  \n  `${g.text}`"
        }
        out += ""
    }
    File(reportDir, "summary.md").writeText(out.joinToString("\n"))
    return out.take(out.indexOf(totals) + 1).joinToString("\n")
}

/** The gap check cannot go on; the message says why and what to change. */
internal class GapCheckException(message: String) : GradleException(message)
