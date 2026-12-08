package sample

import br.com.desha.oracles.Calibration
import br.com.desha.oracles.Constructed
import br.com.desha.oracles.Histories
import br.com.desha.oracles.Law
import br.com.desha.oracles.at
import br.com.desha.oracles.judge
import br.com.desha.oracles.listShrinks
import br.com.desha.oracles.oracleProperty
import kotlin.test.Test

/*
 * The laws. S1 capacity: never more people seated than seats. S2 order: a
 * freed seat goes to whoever has waited longest. S3 once: a person is seated
 * or waiting, never both, never twice. S4 answer: a booking answers whether
 * the person holds a seat after it.
 *
 * How the oracle knows: the model replays the steps over two plain lists.
 */
class SeatsOracle {
    private sealed interface Step {
        data class Book(val who: Int) : Step
        data class Cancel(val who: Int) : Step
    }

    private data class Plan(val capacity: Int, val steps: List<Step>)

    private data class State(val seated: List<String>, val waiting: List<String>, val answers: List<Boolean> = emptyList())

    private fun name(i: Int) = "p$i"

    private fun model(plan: Plan): State {
        val seated = mutableListOf<String>()
        val waiting = mutableListOf<String>()
        val answers = mutableListOf<Boolean>()
        for (s in plan.steps) when (s) {
            is Step.Book -> {
                val p = name(s.who)
                when {
                    p in seated -> Unit
                    seated.size < plan.capacity -> seated += p
                    p !in waiting -> waiting += p
                }
                answers += p in seated
            }
            is Step.Cancel -> {
                val p = name(s.who)
                if (seated.remove(p)) {
                    if (waiting.isNotEmpty()) seated += waiting.removeAt(0)
                } else {
                    waiting.remove(p)
                }
            }
        }
        return State(seated.sorted(), waiting, answers)
    }

    private val histories = Histories<Plan>(
        generate = { r ->
            Plan(1 + r.nextInt(3), List(r.nextInt(25)) { if (r.nextInt(3) < 2) Step.Book(r.nextInt(5)) else Step.Cancel(r.nextInt(5)) })
        },
        shrink = { p -> listShrinks(p.steps).map { p.copy(steps = it) } },
    )

    private val full = Constructed(
        "the bus fills, two wait, the first seated cancels",
        setOf("a freed seat with people waiting"),
        Plan(1, listOf(Step.Book(0), Step.Book(1), Step.Book(2), Step.Cancel(0))),
    )

    private fun reached(p: Plan): Set<String> = buildSet {
        val seated = mutableSetOf<Int>()
        var waiting = 0
        for (s in p.steps) when (s) {
            is Step.Book -> if (seated.size < p.capacity) seated += s.who else waiting++
            is Step.Cancel -> if (s.who in seated && waiting > 0) add("a freed seat with people waiting")
        }
    }

    private val property = oracleProperty(
        id = "seats",
        laws = listOf(
            Law("S1", "Never more people seated than seats.", "sample"),
            Law("S2", "A freed seat goes to whoever has waited longest.", "sample"),
            Law("S3", "A person is seated or waiting, never both, never twice.", "sample"),
            Law("S4", "A booking answers whether the person holds a seat after it.", "sample"),
        ),
        histories = histories,
        resolve = { it },
        driver = { plan, run ->
            val seats = Seats(plan.capacity)
            val answers = mutableListOf<Boolean>()
            for (s in plan.steps) {
                run.note(s.toString())
                when (s) {
                    is Step.Book -> answers += seats.book(name(s.who))
                    is Step.Cancel -> seats.cancel(name(s.who))
                }
            }
            run.observe("state", State(seats.booked.sorted(), seats.queue, answers))
        },
        check = { plan, trace ->
            val seen = trace.at("state") as State
            val owed = model(plan)
            judge {
                holds("state", "S1", seen.seated.size <= plan.capacity, "more people seated than seats")
                holds("state", "S3", seen.seated.none { it in seen.waiting } && seen.seated.toSet().size == seen.seated.size, "someone holds two places")
                differs("state", "S4", seen.answers, owed.answers, "a booking answered wrong about the seat")
                differs("state", "S2", seen, owed, "the seats and the queue are not what the steps leave")
            }
        },
        reached = ::reached,
        constructed = listOf(full),
        calibrations = listOf(
            Calibration("the newest waiter jumps the queue", "S2", full.name) { trace ->
                trace.map { o -> if (o.checkpoint == "state") o.copy(value = (o.value as State).copy(seated = listOf("p2"), waiting = listOf("p1"))) else o }
            },
            Calibration("a full bus answers yes", "S4", full.name) { trace ->
                trace.map { o -> if (o.checkpoint == "state") o.copy(value = (o.value as State).copy(answers = listOf(true, true, true))) else o }
            },
        ),
        owns = listOf(
            "samples/src/commonMain/kotlin/sample/Seats.kt",
        ),
        runs = 300,
    )

    @Test
    fun everyLawHolds() {
        property.verify()
    }
}
