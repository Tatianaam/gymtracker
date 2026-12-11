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
        assertEquals(listOf(12, 0, 0), sets.map { it.reps })
        assertEquals(listOf("", "max", "max"), sets.map { it.target })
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
        assertEquals("c", findBestMatch("ТЯГА КАНТОВ К ГРУДИ", library)?.id)
        // A shorter name is only suggested, not matched automatically.
        assertNull(findBestMatch("жим гантелей", library))
        assertEquals("b", findSuggestion("жим гантелей", library)?.id)
        assertNull(findBestMatch("присед", library))
    }

    private val sample = """
        День 3 — Верх
        Кардио 10 минут, суставная разминка.
        1. Подтягивания на резинке (https://t.me/c/2120489647/33?utm_source=chatgpt.com) — 4×10–12
        2. Отжимания от пола (https://t.me/c/2120489647/133?utm_source=chatgpt.com) — 4×макс.
        3. Тяга штанги к поясу (https://t.me/c/2120489647/39?utm_source=chatgpt.com) — 4×15, 12, 10, 10.
        4. Жим от груди в Хаммере (https://t.me/c/2120489647/139?utm_source=chatgpt.com) — 4×15, 12, 12, 12.
        5. Рычажная тяга (https://t.me/c/2120489647/41?utm_source=chatgpt.com) — 4×15, 12, 12, 12.
        6. Французский жим с гантелями (https://t.me/c/2120489647/173?utm_source=chatgpt.com) — 4×15, 15, 12, 12.

        День 4 — Ноги
        Кардио 10 минут. Суставная разминка, комплекс на мобильность грудного отдела и плечевых суставов.
        1. Сгибание ног в тренажёре лёжа (https://t.me/c/2120489647/88?utm_source=chatgpt.com) — 5×20, 15, 15, 12, 12.
        2. Приседания в Смите (https://t.me/c/2120489647/58?utm_source=chatgpt.com) — 5×20, 15, 12, 10, 10.
        3. Румынская тяга со штангой (https://t.me/c/2120489647/68?utm_source=chatgpt.com) — 5×15, 12, 10, 10, 10.
        4. Сет:
         • Разведение ног в тренажёре (https://t.me/c/2120489647/90?utm_source=chatgpt.com) — 4×20.

         • Экстензия с акцентом на ягодичные (https://t.me/c/2120489647/100?utm_source=chatgpt.com) — 4×15.
    """.trimIndent()

    private val telegramLibrary = listOf(
        LibraryExercise("pull", "Подтягивания в гравитроне", "https://t.me/c/2120489647/33"),
        LibraryExercise("rdl", "Румынская тяга со штангой", "https://t.me/c/2120489647/68"),
    )

    @Test
    fun newFormat_onlyExercisesWithSets() {
        val result = parseTrainerMessage(sample, telegramLibrary)
        assertEquals(
            listOf(
                "Подтягивания в гравитроне", "Отжимания от пола", "Тяга штанги к поясу",
                "Жим от груди в Хаммере", "Рычажная тяга", "Французский жим с гантелями",
                "Сгибание ног в тренажёре лёжа", "Приседания в Смите", "Румынская тяга со штангой",
                "Разведение ног в тренажёре", "Экстензия с акцентом на ягодичные",
            ),
            result.map { it.name },
        )
    }

    @Test
    fun newFormat_setsAndReps() {
        val result = parseTrainerMessage(sample, telegramLibrary).associateBy { it.name }
        val pullUps = result.getValue("Подтягивания в гравитроне").sets
        assertEquals(4, pullUps.size)
        assertTrue(pullUps.all { it.reps == 12 && it.target == "10–12" && it.notes == "" })
        val pushUps = result.getValue("Отжимания от пола").sets
        assertTrue(pushUps.all { it.reps == 0 && it.target == "max" })
        assertEquals(listOf(15, 12, 10, 10), result.getValue("Тяга штанги к поясу").sets.map { it.reps })
        assertEquals(listOf(20, 15, 12, 10, 10), result.getValue("Приседания в Смите").sets.map { it.reps })
        assertEquals(List(4) { 20 }, result.getValue("Разведение ног в тренажёре").sets.map { it.reps })
        assertEquals(List(4) { 15 }, result.getValue("Экстензия с акцентом на ягодичные").sets.map { it.reps })
    }

    @Test
    fun newFormat_matchesByLinkAndCleansLinks() {
        val result = parseTrainerMessage(sample, telegramLibrary)
        val pullUps = result.first()
        assertEquals("pull", pullUps.exerciseId)
        assertTrue(!pullUps.isUnmatched)
        assertEquals("rdl", result.first { it.name == "Румынская тяга со штангой" }.exerciseId)
        val pushUps = result.first { it.name == "Отжимания от пола" }
        assertTrue(pushUps.isUnmatched)
        assertEquals("https://t.me/c/2120489647/133", pushUps.url)
    }

    private val oldStyle = """
        День 3

        Спина, дельты

        Кардио 10 минут, суставная разминка

        1. Подтяивания с резиной 1*12, без резинки 2*макс, 1 * 6 негативы  (можно с утяжелителями)
        2. Жим в Хаммере   4*15,12,12.12
        3. Тяга штанги к поясу  4*15,12,12,12 ( помним про лопатки и растяжение)
        4. Подтягивания 2*макс 3*8-10 с резинкой
        5. Сет: тяга кантов к груди 4*15 + подьем гантелей перед собой сидя 4*15
        6. махи одной рукой 4*12-15
        7. Сгибание ног 4*15
    """.trimIndent()

    private val myLibrary = listOf(
        LibraryExercise("pull", "Подтягивания с резиной", ""),
        LibraryExercise("hammer", "Жим от груди в Хаммере", ""),
        LibraryExercise("raise", "Подъём гантелей перед собой сидя", ""),
        LibraryExercise("curl", "Сгибание ног в тренажёре лёжа", ""),
    )

    @Test
    fun oldStyle_commentsGoToNotes() {
        val result = parseTrainerMessage(oldStyle, myLibrary)
        val pull = result[0].sets
        assertEquals(listOf(12, 0, 0, 6), pull.map { it.reps })
        assertEquals("negatives, можно с утяжелителями", pull[3].notes)
        assertEquals("помним про лопатки и растяжение", result[2].sets.first().notes)
        val chin = result[3].sets
        assertEquals(listOf("max", "max", "8–10", "8–10", "8–10"), chin.map { it.target })
        assertEquals("с резинкой", chin[2].notes)
        assertEquals("", chin[0].notes)
    }

    @Test
    fun oldStyle_dotBetweenNumbersIsAComma() {
        val hammer = parseTrainerMessage(oldStyle, myLibrary)[1]
        assertEquals(listOf(15, 12, 12, 12), hammer.sets.map { it.reps })
        assertEquals(listOf(15, 12, 12, 12), parseRepsInfo("4*15.12.12.12").map { it.reps })
    }

    @Test
    fun oldStyle_typosStillMatch() {
        val result = parseTrainerMessage(oldStyle, myLibrary)
        assertEquals("pull", result[0].exerciseId) // Подтяивания
        assertEquals("raise", result[5].exerciseId) // подьем vs Подъём
    }

    @Test
    fun oldStyle_partialNamesAreSuggested() {
        val result = parseTrainerMessage(oldStyle, myLibrary)
        val hammer = result[1]
        assertTrue(hammer.isUnmatched)
        assertEquals("hammer", hammer.suggestion?.id)
        val curl = result[7]
        assertEquals("Сгибание ног", curl.name)
        assertEquals("curl", curl.suggestion?.id)
        assertNull(result[2].suggestion) // Тяга штанги к поясу: nothing similar
    }

    @Test
    fun names_startWithCapital() {
        val result = parseTrainerMessage(oldStyle, myLibrary)
        assertEquals("Тяга кантов к груди", result[4].name)
        assertEquals("Махи одной рукой", result[6].name)
    }
}
