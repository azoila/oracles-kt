package br.com.desha.oracles

public actual fun oracleEnv(name: String): String? = System.getenv(name)
