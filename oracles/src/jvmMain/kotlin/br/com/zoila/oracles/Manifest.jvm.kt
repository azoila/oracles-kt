package br.com.zoila.oracles

import java.io.File

internal actual fun oracleWriteFile(dir: String, name: String, text: String): Boolean {
    val d = File(dir)
    d.mkdirs()
    File(d, name).writeText(text)
    return true
}
