// Init script for gap-check/gaps.sh: adds an `oracleGapsScript` task to the
// project that holds the oracle, running Pitest's command line over that
// project's JVM-side tests — the Android host tests of a KMP module with
// Android code, else its `jvm()` tests. No Pitest Gradle plugin supports
// AGP 9's KMP library plugin, so the task borrows the test task's classpath
// instead, and the consumer's build files stay untouched.
//
// Properties (set by gaps.sh): oracleProject, oracleTests, oracleTargets,
// oracleMutable (comma-separated class dirs), oracleSources, oracleReport, oraclePlatform (android|jvm).
gradle.projectsEvaluated {
    val target = rootProject.findProperty("oracleProject")?.toString() ?: return@projectsEvaluated
    // Init scripts also reach included builds (build-logic): only the app build has the project.
    val p = rootProject.findProject(target) ?: return@projectsEvaluated
    val pit = p.configurations.create("oracleGapsPitest")
    p.dependencies.add("oracleGapsPitest", "org.pitest:pitest-command-line:1.30.2")
    val android = rootProject.findProperty("oraclePlatform")?.toString() != "jvm"
    val hostTest = p.tasks.named(if (android) "testAndroidHostTest" else "jvmTest", Test::class.java).get()
    p.tasks.register("oracleGapsScript", JavaExec::class.java) {
        dependsOn(hostTest.dependsOn)
        val mutable = rootProject.property("oracleMutable").toString().split(",").map { rootProject.file(it) }
        val testDir = p.layout.buildDirectory.dir(if (android) "classes/kotlin/android/hostTest" else "classes/kotlin/jvm/test").get().asFile
        // The class dirs go ahead of the jars that carry the same classes.
        val cp = p.files(mutable, testDir) + hostTest.classpath
        mainClass.set("org.pitest.mutationtest.commandline.MutationCoverageReport")
        classpath = pit + cp
        doFirst {
            args = listOf(
                "--reportDir", rootProject.property("oracleReport").toString(),
                "--targetClasses", rootProject.property("oracleTargets").toString(),
                "--targetTests", rootProject.property("oracleTests").toString(),
                "--mutableCodePaths", mutable.joinToString(",") { it.path },
                "--sourceDirs", rootProject.property("oracleSources").toString(),
                "--classPath", cp.files.filter { it.exists() }.joinToString(","),
                "--mutators", "STRONGER",
                // Kotlin's own null checks: removing one changes nothing a law can see.
                "--avoidCallsTo", "kotlin.jvm.internal",
                // What the compiler writes for a data class says nothing about the feature.
                "--excludedMethods", "equals,hashCode,toString,copy,copy\$default,component*",
                "--outputFormats", "XML,HTML",
                "--timestampedReports", "false",
                "--threads", "4",
                "--timeoutConst", "8000",
                "--jvmArgs", (rootProject.findProperty("oracleJvmArgs")?.toString() ?: "-Xmx2g"),
            )
        }
    }
}
