package com.tatiana.gymtracker.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WeightPrefillTest {
    @Test
    fun fewerSetsNow_usesTheLastOnes() =
        assertEquals(listOf(20.0, 30.0, 40.0, 50.0), alignWeights(listOf(10.0, 20.0, 30.0, 40.0, 50.0), 4))

    @Test
    fun moreSetsNow_repeatsTheLastWeight() =
        assertEquals(listOf(10.0, 20.0, 30.0, 40.0, 40.0), alignWeights(listOf(10.0, 20.0, 30.0, 40.0), 5))

    @Test
    fun sameCount_keepsOrder() =
        assertEquals(listOf(10.0, 20.0), alignWeights(listOf(10.0, 20.0), 2))

    @Test
    fun noHistory_zeros() = assertEquals(listOf(0.0, 0.0), alignWeights(emptyList(), 2))
}
