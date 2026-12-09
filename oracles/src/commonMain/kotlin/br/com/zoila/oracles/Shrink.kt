package br.com.zoila.oracles

/** Delta debugging: drop chunks, halving the chunk size, while [stillFails]. */
public fun <K> shrink(events: List<K>, stillFails: (List<K>) -> Boolean): List<K> {
    var current = events
    var chunk = maxOf(1, current.size / 2)
    while (chunk >= 1) {
        var i = 0
        var removed = false
        while (i < current.size) {
            val candidate = current.subList(0, i) + current.subList(minOf(current.size, i + chunk), current.size)
            if (candidate.size < current.size && stillFails(candidate)) {
                current = candidate
                removed = true
            } else {
                i += chunk
            }
        }
        if (!removed) chunk /= 2
    }
    return current
}

/**
 * Smaller lists than [list]: halves first, then chunks, then single elements
 * removed, then each element replaced by its own smaller values ([element]).
 */
public fun <K> listShrinks(list: List<K>, element: (K) -> Sequence<K> = { emptySequence() }): Sequence<List<K>> = sequence {
    var chunk = list.size / 2
    while (chunk >= 1) {
        var i = 0
        while (i < list.size) {
            yield(list.subList(0, i) + list.subList(minOf(list.size, i + chunk), list.size))
            i += chunk
        }
        chunk /= 2
    }
    for (i in list.indices) {
        for (smaller in element(list[i])) yield(list.toMutableList().also { it[i] = smaller })
    }
}

/** Smaller ints toward [target]: the target itself, then halfway, then one step. */
public fun intShrinks(n: Int, target: Int = 0): Sequence<Int> = sequence {
    if (n == target) return@sequence
    yield(target)
    val half = target + (n - target) / 2
    if (half != target && half != n) yield(half)
    val step = if (n > target) n - 1 else n + 1
    if (step != target && step != half) yield(step)
}
