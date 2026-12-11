package com.tatiana.gymtracker.data

/**
 * Lines up the weights of the last execution with a new number of sets.
 *
 * - Last time 5 sets, now 4: use sets 2, 3, 4, 5 (the last four).
 * - Last time 4 sets, now 5: sets 1–4 as before, set 5 repeats set 4's weight.
 * - No history: all zero.
 */
fun alignWeights(lastWeights: List<Double>, setCount: Int): List<Double> = when {
    setCount <= 0 -> emptyList()
    lastWeights.isEmpty() -> List(setCount) { 0.0 }
    lastWeights.size >= setCount -> lastWeights.takeLast(setCount)
    else -> lastWeights + List(setCount - lastWeights.size) { lastWeights.last() }
}
