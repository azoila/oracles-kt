package br.com.desha.oracles

import kotlin.random.Random

/** A weighted choice between event kinds: the grammar of a generated history. */
public class Grammar<K>(private val entries: List<Pair<Int, K>>) {
    private val total = entries.sumOf { it.first }

    init {
        require(entries.isNotEmpty() && entries.all { it.first > 0 }) { "weights must be positive" }
    }

    /** One kind, drawn by weight. */
    public fun pick(random: Random): K {
        var n = random.nextInt(total)
        for ((weight, kind) in entries) {
            if (n < weight) return kind
            n -= weight
        }
        error("unreachable")
    }

    /** A history of [min]..[max] events. */
    public fun history(random: Random, min: Int, max: Int): List<K> =
        List(min + random.nextInt(max - min + 1)) { pick(random) }
}

/** `grammar(3 to Op.Inc, 1 to Op.Reset)`: weights first, then the kind. */
public fun <K> grammar(vararg entries: Pair<Int, K>): Grammar<K> = Grammar(entries.toList())
