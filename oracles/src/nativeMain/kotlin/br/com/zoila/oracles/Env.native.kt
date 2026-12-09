package br.com.zoila.oracles

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.posix.getenv

@OptIn(ExperimentalForeignApi::class)
public actual fun oracleEnv(name: String): String? = getenv(name)?.toKString()
