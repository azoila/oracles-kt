package br.com.zoila.oracles.gradle

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome

/**
 * The plugin in a consumer build: a Kotlin Multiplatform module holding the sample's Seats and
 * SeatsOracle, the kit from Maven Central, `oracleGaps --oracle=sample.SeatsOracle` with the
 * configuration cache on. Slow (downloads Kotlin and Pitest once), so one end-to-end run.
 */
class OracleGapsFunctionalTest {

    private val kit = System.getProperty("oracles.kitVersion")
    private val kotlin = System.getProperty("oracles.kotlinVersion")
    private val samples = File(System.getProperty("oracles.samplesDir"))

    @Test
    fun theGapCheckRunsFromTheManifestAndWritesTheSummary() {
        val dir = createTempDirectory("oracle-gaps-consumer").toFile()
        dir.resolve("settings.gradle.kts").writeText(
            """
            pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }
            dependencyResolutionManagement { repositories { mavenCentral() } }
            rootProject.name = "consumer"
            include(":app")
            """.trimIndent(),
        )
        dir.resolve("gradle.properties").writeText("org.gradle.jvmargs=-Xmx1g\n")
        dir.resolve("app/build.gradle.kts").apply { parentFile.mkdirs() }.writeText(
            """
            plugins {
                kotlin("multiplatform") version "$kotlin"
                id("br.com.zoila.oracles")
            }
            kotlin {
                jvm()
                sourceSets.commonTest.dependencies {
                    implementation("br.com.zoila.oracles:oracles:$kit")
                    implementation(kotlin("test"))
                }
            }
            oracles { threads.set(2) }
            """.trimIndent(),
        )
        samples.resolve("commonMain/kotlin/sample/Seats.kt").copyTo(dir.resolve("app/src/commonMain/kotlin/sample/Seats.kt"))
        val oracle = samples.resolve("commonTest/kotlin/sample/SeatsOracle.kt").readText()
            .replace("\"samples/src/commonMain/kotlin/sample/Seats.kt\"", "\"app/src/commonMain/kotlin/sample/Seats.kt\"")
        assertTrue("\"app/src/commonMain/kotlin/sample/Seats.kt\"" in oracle, "the sample's owns moved")
        dir.resolve("app/src/commonTest/kotlin/sample/SeatsOracle.kt").apply { parentFile.mkdirs() }.writeText(oracle)

        val result = GradleRunner.create()
            .withProjectDir(dir)
            .withPluginClasspath()
            .withArguments(":app:oracleGaps", "--oracle=sample.SeatsOracle", "--configuration-cache", "--stacktrace")
            .forwardOutput()
            .build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":app:oracleManifest")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":app:oracleGaps")?.outcome)
        assertTrue("oracle gaps: seats owns 1 entries" in result.output, result.output)
        val manifest = dir.resolve("app/build/oracle-gaps/manifest/seats.json").readText()
        assertTrue("\"app/src/commonMain/kotlin/sample/Seats.kt\"" in manifest, manifest)
        val summary = dir.resolve("app/build/oracle-gaps/SeatsOracle/summary.md").readText()
        assertTrue("# Oracle gaps — SeatsOracle" in summary, summary)
        assertTrue("17 owned mutants; 0 need a look (survived or not reached)." in summary, summary)
    }
}
