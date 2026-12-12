package br.com.zoila.oracles.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions
import org.gradle.api.tasks.testing.testng.TestNGOptions

/**
 * `oracles { }`: how the gap check runs in this module.
 *
 * ```
 * oracles {
 *     jvmArgs.add("-Djdbc.drivers=org.sqlite.JDBC")   // flags for the mutated test runs
 * }
 * ```
 */
public abstract class OraclesExtension {
    /** The test task the oracles run under; default `testAndroidHostTest`, else `jvmTest`, else `test`. */
    public abstract val testTask: Property<String>

    /** `auto` (Android host tests when an owned module has Android code, else JVM), `android` or `jvm`. */
    public abstract val platform: Property<String>

    /** The Pitest command line version resolved for the check. */
    public abstract val pitestVersion: Property<String>

    /** JVM flags for the mutated test runs. */
    public abstract val jvmArgs: ListProperty<String>

    public abstract val threads: Property<Int>

    /** Pitest's mutator group. */
    public abstract val mutators: Property<String>
}

/**
 * The oracles-kt gap check as Gradle tasks: `oracleGaps --oracle=<test class>` runs the oracle
 * once to read its manifest (`oracleManifest`), then Pitest over its tests, mutating only the
 * code its manifest owns. Needs oracles-kt 0.2.0 or later in the module's tests.
 */
public class OraclesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val ext = project.extensions.create("oracles", OraclesExtension::class.java).apply {
            platform.convention("auto")
            pitestVersion.convention(PITEST_VERSION)
            jvmArgs.convention(listOf("-Xmx2g"))
            threads.convention(4)
            mutators.convention("STRONGER")
        }
        ext.testTask.convention(
            project.provider {
                listOf("testAndroidHostTest", "jvmTest", "test").firstOrNull { it in project.tasks.names }
                    ?: throw GapCheckException("no JVM-side test task in ${project.path}: set oracles { testTask = \"…\" }")
            },
        )

        val pitest = project.configurations.create("oraclesPitest") { c ->
            c.isCanBeConsumed = false
            c.isVisible = false
            c.description = "Pitest for the oracle gap check."
            c.defaultDependencies { deps ->
                deps.add(project.dependencies.create("org.pitest:pitest-command-line:${ext.pitestVersion.get()}"))
            }
        }
        val manifestDir = project.layout.buildDirectory.dir("oracle-gaps/manifest")
        fun host(): Test = project.tasks.named(ext.testTask.get(), Test::class.java).get()

        val gaps = project.tasks.register("oracleGaps", OracleGapsTask::class.java)
        val oracle = gaps.flatMap { it.oracle }

        val manifest = project.tasks.register("oracleManifest", Test::class.java) { t ->
            t.group = "verification"
            t.description = "Runs the oracle named by oracleGaps --oracle to write its manifest, and nothing else."
            val h = host()
            t.testClassesDirs = h.testClassesDirs
            t.classpath = h.classpath
            t.javaLauncher.set(h.javaLauncher)
            t.workingDir = h.workingDir
            t.systemProperties(h.systemProperties)
            t.jvmArgs(h.jvmArgs.orEmpty())
            when (h.options) {
                is JUnitPlatformOptions -> t.useJUnitPlatform()
                is TestNGOptions -> t.useTestNG()
                else -> t.useJUnit()
            }
            t.reports.html.required.set(false)
            t.outputs.upToDateWhen { false }
            t.doFirst { task ->
                val test = task as Test
                val dir = manifestDir.get().asFile
                dir.deleteRecursively()
                val name = oracle.orNull ?: throw GapCheckException("name the oracle: oracleGaps --oracle=<test class>")
                test.filter.includeTestsMatching(name)
                // Each property writes its declaration and returns without playing anything.
                test.environment("ORACLE_MANIFEST_DIR", dir.absolutePath)
                test.environment("ORACLE_MANIFEST_ONLY", "1")
            }
        }

        gaps.configure { t ->
            t.group = "verification"
            t.description = "Pitest over an oracle's tests, mutating only what its manifest owns: oracleGaps --oracle=<test class>."
            t.dependsOn(manifest)
            val h = host()
            t.manifestDir.set(manifestDir)
            t.buildRoot.set(project.rootDir)
            t.reportsDir.set(project.layout.buildDirectory.dir("oracle-gaps"))
            t.pitestClasspath.from(pitest)
            t.testClasspath.from(h.classpath)
            t.testClassesDirs.from(h.testClassesDirs)
            t.launcher.set(h.javaLauncher)
            t.platform.set(ext.platform)
            t.jvmArgs.set(ext.jvmArgs)
            t.threads.set(ext.threads)
            t.mutators.set(ext.mutators)
            t.alsoTests.convention(emptyList())
        }
    }

    private companion object {
        const val PITEST_VERSION = "1.30.2"
    }
}
