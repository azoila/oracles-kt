package sample

/**
 * Seats on one bus: a booking takes a seat if one is free, a cancel gives the
 * person's seat back, and a person holds at most one seat.
 */
class Seats(private val capacity: Int) {
    private val holders = linkedSetOf<String>()
    private val waiting = ArrayDeque<String>()

    val booked: List<String> get() = holders.toList()
    val queue: List<String> get() = waiting.toList()

    fun book(person: String): Boolean {
        if (person in holders) return true
        if (holders.size < capacity) {
            holders += person
            return true
        }
        if (person !in waiting) waiting.addLast(person)
        return false
    }

    /** The first person waiting takes the freed seat. */
    fun cancel(person: String) {
        if (!holders.remove(person)) {
            waiting.remove(person)
            return
        }
        waiting.removeFirstOrNull()?.let { holders += it }
    }
}
