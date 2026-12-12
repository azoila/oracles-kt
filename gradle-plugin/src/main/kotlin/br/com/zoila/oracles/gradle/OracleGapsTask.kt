package br.com.zoila.oracles.gradle

import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.api.tasks.options.Option
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.ExecOperations

/**
 * The gap check for one oracle: reads the manifest [OraclesPlugin]'s `oracleManifest` task
 * wrote, runs Pitest over the oracle's tests mutating only what it owns (fixed seeds only,
 * so two runs over the same code agree), and writes `summary.md` in [reportDir].
 *
 * ```
 * ./gradlew :app:oracleGaps --oracle=com.example.SeatsOracle
 * ```
 */
@UntrackedTask(because = "Pitest decides what to rerun; the report is always rewritten")
public abstract class OracleGapsTask : DefaultTask() {

    /** The oracle's test class; its manifest says what it owns. */
    @get:Input
    @get:Option(option = "oracle", description = "The oracle's test class, e.g. com.example.SeatsOracle")
    public abstract val oracle: Property<String>

    /** More test classes Pitest runs against the mutants (calibrations kept elsewhere). */
    @get:Input
    @get:Option(option = "also", description = "Another test class to run against the mutants (repeatable)")
    public abstract val alsoTests: ListProperty<String>

    @get:Internal
    internal abstract val manifestDir: DirectoryProperty

    /** Paths in `owns` are relative to this directory: the root of the build. */
    @get:Internal
    internal abstract val buildRoot: DirectoryProperty

    @get:Internal
    internal abstract val reportsDir: DirectoryProperty

    @get:Classpath
    internal abstract val pitestClasspath: ConfigurableFileCollection

    @get:Classpath
    internal abstract val testClasspath: ConfigurableFileCollection

    @get:Classpath
    internal abstract val testClassesDirs: ConfigurableFileCollection

    @get:Nested
    @get:Optional
    internal abstract val launcher: Property<JavaLauncher>

    @get:Input
    internal abstract val platform: Property<String>

    @get:Input
    internal abstract val jvmArgs: ListProperty<String>

    @get:Input
    internal abstract val threads: Property<Int>

    @get:Input
    internal abstract val mutators: Property<String>

    @get:Inject
    internal abstract val exec: ExecOperations

    @TaskAction
    internal fun check() {
        val oracle = oracle.orNull ?: throw GapCheckException("name the oracle: oracleGaps --oracle=<test class>")
        val simple = oracle.substringAfterLast(".")
        val root = buildRoot.get().asFile
        val declared = readManifests(manifestDir.get().asFile, oracle)
        if (declared.owns.isEmpty()) throw GapCheckException("$simple owns nothing: list the production files it holds in `owns`")

        val targets = sortedSetOf<String>()
        val mutable = linkedSetOf<File>()
        val sources = linkedSetOf<File>()
        val owned = mutableListOf<Owned>()
        for (entry in declared.owns) {
            val path = entry.substringBefore("#")
            val function = entry.substringAfter("#", "").ifEmpty { null }
            val file = File(root, path)
            if (!file.isFile) throw GapCheckException("owns entry names a missing file: $path")
            val (pkg, names) = classesIn(file.readText(), file.name)
            targets += names
            val module = File(root, moduleOf(path))
            val platform = platformOf(module)
            mutable += module.resolve(if (platform == "android") "build/classes/kotlin/android/main" else "build/classes/kotlin/jvm/main")
            for (set in listOf("commonMain", if (platform == "android") "androidMain" else "jvmMain")) {
                module.resolve("src/$set/kotlin").takeIf { it.isDirectory }?.let { sources += it }
            }
            owned += Owned(pkg, file.name, function, path)
        }

        val report = reportsDir.get().asFile.resolve(simple)
        report.mkdirs()
        // The class dirs go ahead of the jars that carry the same classes.
        val cp = (mutable + testClassesDirs.files + testClasspath.files).filter { it.exists() }
        logger.lifecycle("oracle gaps: ${declared.ids.joinToString()} owns ${declared.owns.size} entries; running Pitest…")
        val log = report.resolve("pitest.log")
        val result = log.outputStream().use { out ->
            exec.javaexec { spec ->
                launcher.orNull?.let { spec.executable = it.executablePath.asFile.absolutePath }
                spec.workingDir = root
                spec.classpath(pitestClasspath, cp)
                spec.mainClass.set("org.pitest.mutationtest.commandline.MutationCoverageReport")
                // Fixed seeds only: a lucky random history must not decide a mutant.
                spec.environment("ORACLE_FIXED_ONLY", "1")
                spec.standardOutput = out
                spec.errorOutput = out
                spec.isIgnoreExitValue = true
                spec.args(
                    "--reportDir", report.absolutePath,
                    "--targetClasses", targets.joinToString(","),
                    "--targetTests", (listOf(oracle) + alsoTests.get()).joinToString(","),
                    "--mutableCodePaths", mutable.joinToString(",") { it.absolutePath },
                    "--sourceDirs", sources.joinToString(",") { it.absolutePath },
                    "--classPath", cp.joinToString(",") { it.absolutePath },
                    "--mutators", mutators.get(),
                    // Kotlin's own null checks: removing one changes nothing a law can see.
                    "--avoidCallsTo", "kotlin.jvm.internal",
                    // What the compiler writes for a data class says nothing about the feature.
                    "--excludedMethods", "equals,hashCode,toString,copy,copy\$default,component*",
                    "--outputFormats", "XML,HTML",
                    "--timestampedReports", "false",
                    "--threads", threads.get().toString(),
                    "--timeoutConst", "8000",
                    "--jvmArgs", jvmArgs.get().joinToString(","),
                )
            }
        }
        if (result.exitValue != 0) {
            throw GapCheckException("Pitest failed (log: $log)\n" + log.readLines().takeLast(25).joinToString("\n"))
        }
        val head = summarize(report, root, owned, declared.equivalent, simple)
        logger.lifecycle(head)
        logger.lifecycle("\nFull report: ${report.resolve("summary.md")} (HTML: index.html)")
    }

    /** Where an owned module's tests run: Android host tests when it has Android code, else the JVM target. */
    private fun platformOf(module: File): String = platform.get().takeIf { it != "auto" }
        ?: if (module.resolve("src/androidMain").isDirectory || module.resolve("src/androidHostTest").isDirectory) "android" else "jvm"
}
