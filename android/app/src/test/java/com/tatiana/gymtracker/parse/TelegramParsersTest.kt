package com.tatiana.gymtracker.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramParsersTest {

    private val library = listOf(
        LibraryExercise("a", "Подтягивания с резиной", "https://t.me/c/1/1"),
        LibraryExercise("b", "Жим гантелей сидя", "https://t.me/c/1/2"),
        LibraryExercise("c", "Тяга кантов к груди", "https://t.me/c/1/3"),
    )

    @Test
    fun exerciseList_pairsNamesWithLinks() {
        val text = """
            - Exercise One
            https://t.me/c/channel/123

            – Exercise Two
            https://t.me/c/channel/124

            - No link yet
        """.trimIndent()
        val result = parseTelegramExerciseList(text)
        assertEquals(
            listOf(
                TelegramExercise("Exercise One", "https://t.me/c/channel/123"),
                TelegramExercise("Exercise Two", "https://t.me/c/channel/124"),
            ),
            result,
        )
    }

    @Test
    fun reps_listAndRepeatLast() {
        val sets = parseRepsInfo("4*15,12")
        assertEquals(listOf(15, 12, 12, 12), sets.map { it.reps })
    }

    @Test
    fun reps_maxAndSeveralGroups() {
        val sets = parseRepsInfo("1*12, без резинки 2*макс")
        assertEquals(listOf(12, MAX_REPS_PLACEHOLDER, MAX_REPS_PLACEHOLDER), sets.map { it.reps })
    }

    @Test
    fun reps_negatives() {
        val sets = parseRepsInfo("3*10 негативы")
        assertEquals(3, sets.size)
        assertTrue(sets.all { it.notes == "negatives" })
    }

    @Test
    fun reps_unparseableGivesOneEmptySet() {
        assertEquals(listOf(ParsedSet()), parseRepsInfo("что-то"))
    }

    @Test
    fun message_numberedLinesMatchLibrary() {
        val text = """
            1. Подтягивания с резиной 1*12, без резинки 2*макс
            2. Жим гантелей сидя 4*15,12,12,12
            10. Новое упражнение 3*20
        """.trimIndent()
        val result = parseTrainerMessage(text, library)
        assertEquals(3, result.size)
        assertEquals("a", result[0].exerciseId)
        assertEquals(3, result[0].sets.size)
        assertEquals("b", result[1].exerciseId)
        assertEquals(listOf(15, 12, 12, 12), result[1].sets.map { it.reps })
        assertNull(result[2].exerciseId)
        assertTrue(result[2].isUnmatched)
        assertEquals("Новое упражнение", result[2].name)
    }

    @Test
    fun message_supersetLine() {
        val text = "Сет: тяга кантов к груди 4*15 + жим гантелей сидя 3*10"
        val result = parseTrainerMessage(text, library)
        assertEquals(listOf("c", "b"), result.map { it.exerciseId })
        assertEquals(4, result[0].sets.size)
        assertEquals(3, result[1].sets.size)
    }

    @Test
    fun match_caseInsensitiveAndPartial() {
        assertEquals("b", findBestMatch("жим гантелей", library)?.id)
        assertEquals("c", findBestMatch("ТЯГА КАНТОВ К ГРУДИ", library)?.id)
        assertNull(findBestMatch("присед", library))
    }
}
