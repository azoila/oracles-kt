package br.com.zoila.oracles

public actual fun oracleEnv(name: String): String? = System.getenv(name)
