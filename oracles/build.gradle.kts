plugins {
    alias(libs.plugins.kotlin.multiplatform)
    `maven-publish`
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

publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("oracles-kt")
            description.set("Behavioural oracles for Kotlin Multiplatform: laws checked against an independent model over generated histories, with calibrations, reach and a mutation gap check.")
            licenses {
                license {
                    name.set("MIT")
                    url.set("https://opensource.org/license/mit")
                }
            }
        }
    }
}
