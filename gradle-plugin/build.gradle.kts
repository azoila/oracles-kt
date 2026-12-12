import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-gradle-plugin`
    alias(libs.plugins.maven.publish)
}

// The Gradle plugin: the gap check as a task, `oracleGaps --oracle=<test class>`.
// No runtime dependencies: Pitest is resolved in the consumer's build.
kotlin {
    explicitApi()
    jvmToolchain(17)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        // Gradle compiles build scripts with its own, older Kotlin: metadata it can read.
        languageVersion.set(KotlinVersion.KOTLIN_2_1)
        apiVersion.set(KotlinVersion.KOTLIN_2_1)
    }
}

gradlePlugin {
    website.set("https://github.com/azoila/oracles-kt")
    vcsUrl.set("https://github.com/azoila/oracles-kt")
    plugins {
        create("oracles") {
            id = "br.com.zoila.oracles"
            implementationClass = "br.com.zoila.oracles.gradle.OraclesPlugin"
            displayName = "oracles-kt"
            description = "The oracles-kt gap check: Pitest over an oracle's tests, mutating only what the oracle owns."
        }
    }
}

dependencies {
    compileOnly(kotlin("stdlib"))
    testImplementation(kotlin("stdlib"))
    testImplementation(kotlin("test"))
    testImplementation(gradleTestKit())
}

tasks.test {
    useJUnitPlatform()
    // The functional test builds a consumer project: Kotlin, the kit from Maven Central, Pitest.
    systemProperty("oracles.kitVersion", "0.2.0")
    systemProperty("oracles.kotlinVersion", libs.versions.kotlin.get())
    systemProperty("oracles.samplesDir", rootProject.file("samples/src").absolutePath)
    maxHeapSize = "1g"
}

mavenPublishing {
    publishToMavenCentral(automaticRelease = true)
    if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
    coordinates(artifactId = "oracles-gradle-plugin")
    pom {
        name.set("oracles-kt Gradle plugin")
        description.set("The oracles-kt gap check as a Gradle task: Pitest over an oracle's tests, mutating only the code the oracle owns.")
        url.set("https://github.com/azoila/oracles-kt")
        inceptionYear.set("2026")
        licenses {
            license {
                name.set("MIT")
                url.set("https://opensource.org/license/mit")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("azoila")
                name.set("the oracles-kt authors")
                url.set("https://github.com/azoila")
            }
        }
        scm {
            url.set("https://github.com/azoila/oracles-kt")
            connection.set("scm:git:https://github.com/azoila/oracles-kt.git")
            developerConnection.set("scm:git:ssh://git@github.com/azoila/oracles-kt.git")
        }
    }
}
