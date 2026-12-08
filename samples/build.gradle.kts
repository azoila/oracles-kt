plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// A worked example, not published: a small feature and the oracle that holds it,
// also the target the gap check is tried on (gap-check/gaps.sh sample.SeatsOracle).
kotlin {
    jvmToolchain(17)
    jvm()

    sourceSets {
        commonTest.dependencies {
            implementation(project(":oracles"))
            implementation(kotlin("test"))
        }
    }
}
