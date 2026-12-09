plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.maven.publish)
}

// The runtime has no dependencies: it is used from test source sets, where
// every extra library is one more version for the consumer to align.
kotlin {
    explicitApi()
    jvmToolchain(17)
    // Bytecode for Java 11, so Android modules and older JVMs can inline the kit.
    jvm {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
    }
    iosArm64()
    iosSimulatorArm64()
    macosArm64()
    linuxX64()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// Maven Central through the Central Portal. The release workflow passes the
// portal token and the signing key as ORG_GRADLE_PROJECT_* variables; without
// a key (a local publishToMavenLocal) the artifacts go out unsigned.
mavenPublishing {
    publishToMavenCentral(automaticRelease = true)
    if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
    coordinates(artifactId = "oracles")
    pom {
        name.set("oracles-kt")
        description.set("Behavioural oracles for Kotlin Multiplatform: laws checked against an independent model over generated histories, with calibrations, reach and a mutation gap check.")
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
