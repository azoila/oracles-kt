package br.com.zoila.oracles

// The gap check runs on the JVM; native test runs do not write manifests.
internal actual fun oracleWriteFile(dir: String, name: String, text: String): Boolean = false
