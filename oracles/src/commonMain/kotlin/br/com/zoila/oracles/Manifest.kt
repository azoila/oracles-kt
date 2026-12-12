package br.com.zoila.oracles

/** The manifest format; tools reading it refuse a version they do not know. */
public const val MANIFEST_VERSION: Int = 1

/**
 * Writes [text] to the file [name] in [dir], creating [dir]. Returns false
 * where the platform does not write files (native: the gap check runs on the
 * JVM, so only the JVM writes manifests).
 */
internal expect fun oracleWriteFile(dir: String, name: String, text: String): Boolean

/**
 * What a small-form oracle declares about itself, so tools read it from a
 * manifest instead of the source: its [laws], the production code it [owns]
 * (`path/to/File.kt` or `path/to/File.kt#function`) and the gap-check
 * survivors judged [equivalent] (`"File.kt | code fragment | why"`).
 *
 * ```
 * private val declared = OracleDeclaration(
 *     id = "counter",
 *     laws = listOf(Law("C1", "The value is the sum of the steps since the last reset.", "spec 2026-12-08")),
 *     owns = listOf("src/commonMain/kotlin/…/Counter.kt"),
 * )
 * @Test fun counter() = forAllHistories("counter", 500, { r -> ops.history(r, 5, 40) }, declared, ::play)
 * ```
 */
public class OracleDeclaration(
    public val id: String,
    public val laws: List<Law> = emptyList(),
    public val owns: List<String> = emptyList(),
    public val equivalent: List<String> = emptyList(),
    /** The master seeds [forAllHistories] always plays, ahead of the random one. */
    public val fixedSeeds: List<Long> = listOf(DEFAULT_SEED),
) {
    /** Refuses a declaration that contradicts itself; throws [OracleDataError]. */
    public fun validate() {
        val problems = lawProblems(laws) + equivalentProblems(equivalent)
        if (problems.isNotEmpty()) throw OracleDataError("$id: the declaration is inconsistent:\n- " + problems.joinToString("\n- "))
    }

    /** The declaration as JSON, the same format [OracleProperty.manifest] writes. Validates first. */
    public fun manifest(): String =
        validate().let { manifestJson("histories", id, laws, emptySet(), emptyList(), emptyList(), owns, equivalent, null, fixedSeeds) }
}

/**
 * Under ORACLE_MANIFEST_DIR, writes `<dir>/<id>.json`; returns true when
 * ORACLE_MANIFEST_ONLY says to stop there.
 */
internal fun writeManifestIfAsked(id: String, manifest: () -> String): Boolean {
    val dir = oracleEnv("ORACLE_MANIFEST_DIR") ?: return false
    oracleWriteFile(dir, manifestFileName(id), manifest())
    return oracleEnv("ORACLE_MANIFEST_ONLY") != null
}

/** `<id>.json`, with anything but letters, digits, `.`, `_` and `-` replaced, so an id is always one file name. */
internal fun manifestFileName(id: String): String =
    id.map { if (it.isLetterOrDigit() || it in "._-") it else '_' }.joinToString("") + ".json"

internal fun lawProblems(laws: List<Law>): List<String> {
    val ids = laws.map { it.id }
    return if (ids.size != ids.toSet().size) listOf("law ids repeat: $ids") else emptyList()
}

internal fun equivalentProblems(equivalent: List<String>): List<String> = equivalent.mapNotNull { e ->
    val parts = e.split("|").map { it.trim() }
    if (parts.size != 3 || parts.any { it.isEmpty() }) "equivalent entry must be 'File.kt | code fragment | why': $e" else null
}

/** A property's declaration as JSON: what tools (the gap check, reports) read instead of the source. */
internal fun manifestJson(
    form: String,
    id: String,
    laws: List<Law>,
    states: Set<String>,
    constructed: List<Constructed<*>>,
    calibrations: List<Calibration>,
    owns: List<String>,
    equivalent: List<String>,
    runs: Int?,
    fixedSeeds: List<Long>,
): String = buildString {
    append("{\n")
    append("  \"manifestVersion\": ").append(MANIFEST_VERSION).append(",\n")
    // "property" (oracleProperty) or "histories" (forAllHistories with an OracleDeclaration).
    append("  \"form\": ").json(form).append(",\n")
    append("  \"id\": ").json(id).append(",\n")
    append("  \"laws\": ").array(laws) { l ->
        append("{\"id\": ").json(l.id)
        append(", \"statement\": ").json(l.statement)
        append(", \"authority\": ").json(l.authority)
        append(", \"limits\": ").json(l.limits)
        append("}")
    }.append(",\n")
    append("  \"states\": ").array(states.toList()) { json(it) }.append(",\n")
    append("  \"constructed\": ").array(constructed) { c ->
        append("{\"name\": ").json(c.name).append(", \"enters\": ").inlineArray(c.enters.toList()).append("}")
    }.append(",\n")
    append("  \"calibrations\": ").array(calibrations) { c ->
        append("{\"name\": ").json(c.name).append(", \"law\": ").json(c.law).append(", \"history\": ").json(c.history).append("}")
    }.append(",\n")
    append("  \"owns\": ").array(owns) { json(it) }.append(",\n")
    append("  \"equivalent\": ").array(equivalent) { e ->
        val (file, fragment, why) = e.split("|").map { it.trim() }
        append("{\"file\": ").json(file).append(", \"fragment\": ").json(fragment).append(", \"why\": ").json(why).append("}")
    }.append(",\n")
    append("  \"runs\": ").append(runs ?: "null").append(",\n")
    // Seeds as strings: a Long does not survive a JSON reader that parses numbers as doubles.
    append("  \"fixedSeeds\": ").array(fixedSeeds) { json(it.toString()) }.append("\n")
    append("}\n")
}

private fun <T> StringBuilder.array(items: List<T>, item: StringBuilder.(T) -> Unit): StringBuilder {
    if (items.isEmpty()) return append("[]")
    append("[\n")
    items.forEachIndexed { i, t ->
        append("    ")
        item(t)
        append(if (i < items.size - 1) ",\n" else "\n")
    }
    return append("  ]")
}

private fun StringBuilder.inlineArray(items: List<String>): StringBuilder {
    append("[")
    items.forEachIndexed { i, t -> if (i > 0) append(", "); json(t) }
    return append("]")
}

private fun StringBuilder.json(s: String?): StringBuilder {
    if (s == null) return append("null")
    append('"')
    for (c in s) when {
        c == '"' -> append("\\\"")
        c == '\\' -> append("\\\\")
        c == '\n' -> append("\\n")
        c == '\r' -> append("\\r")
        c == '\t' -> append("\\t")
        c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
        else -> append(c)
    }
    return append('"')
}
