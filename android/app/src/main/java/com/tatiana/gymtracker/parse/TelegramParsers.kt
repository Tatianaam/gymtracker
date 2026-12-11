package com.tatiana.gymtracker.parse

/** A set as written in a trainer message. */
data class ParsedSet(
    val weight: Double = 0.0,
    val reps: Int = 0,
    val duration: Int = 0,
    val notes: String = "",
)

/** Library item as needed by the trainer-message matcher. */
data class LibraryExercise(val id: String, val name: String, val url: String)

data class ParsedTrainerExercise(
    val exerciseId: String?,
    val name: String,
    val url: String,
    val sets: List<ParsedSet>,
    val isUnmatched: Boolean,
    /** Original name and reps text, kept for unmatched lines. */
    val originalName: String,
    val repsInfo: String,
)

data class TelegramExercise(val name: String, val url: String)

/**
 * Parses an exercise list pasted from the Telegram channel:
 *
 *     - Exercise Name
 *     https://t.me/c/channel/123
 *
 * An exercise is kept only once its link has been seen.
 */
fun parseTelegramExerciseList(text: String): List<TelegramExercise> {
    val result = mutableListOf<TelegramExercise>()
    var currentName: String? = null
    var currentUrl: String? = null

    for (raw in text.lines()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        when {
            line.startsWith("http") -> currentUrl = line
            line.startsWith("-") || line.startsWith("–") -> {
                if (currentName != null && currentUrl != null) {
                    result += TelegramExercise(currentName, currentUrl)
                }
                val name = line.replace(Regex("^[-–]\\s*"), "").trim()
                if (name.isNotEmpty()) {
                    currentName = name
                    currentUrl = null
                }
            }
        }
    }
    if (currentName != null && currentUrl != null) {
        result += TelegramExercise(currentName, currentUrl)
    }
    return result
}

private val SET_PART = Regex("^(.+?)\\s+(\\d+\\*[\\d,]+.*)$")
private val NUMBERED_LINE = Regex("^(?:\\d+|[-.])\\s*(.+?)\\s+(\\d+\\*[\\d,]+.*?)$")
private val LEADING_JUNK = Regex("^[.\\-\\s]+")
private val REPS_PATTERN = Regex(
    "(\\d+)\\s*\\*\\s*((?:\\d+|макс)(?:\\s*,\\s*(?:\\d+|макс))*)(?:\\s+([^\\d,]+?))?(?=\\s+\\d+\\s*\\*|$|,)",
    RegexOption.IGNORE_CASE,
)

/** Reps value used for "макс" (max). */
const val MAX_REPS_PLACEHOLDER = 15

/**
 * Parses a trainer message such as
 *
 *     1. Подтягивания с резиной 1*12, без резинки 2*макс
 *     2. Жим гантелей сидя 4*15,12,12,12
 *     Сет: тяга кантов к груди 4*15 + жим 3*10
 *
 * and matches each exercise against the library.
 */
fun parseTrainerMessage(text: String, library: List<LibraryExercise>): List<ParsedTrainerExercise> {
    val parsed = mutableListOf<ParsedTrainerExercise>()

    fun add(rawName: String, repsInfo: String) {
        val name = rawName.trim().replace(LEADING_JUNK, "")
        val sets = parseRepsInfo(repsInfo)
        val found = findBestMatch(name, library)
        parsed += if (found != null) {
            ParsedTrainerExercise(found.id, found.name, found.url, sets, false, name, repsInfo)
        } else {
            ParsedTrainerExercise(null, name, "", sets, true, name, repsInfo)
        }
    }

    for (line in text.lines().filter { it.isNotBlank() }) {
        if (line.contains("Сет:") && line.contains("+")) {
            val content = line.substringAfter("Сет:")
            for (part in content.split("+")) {
                val match = SET_PART.find(part.trim()) ?: continue
                add(match.groupValues[1], match.groupValues[2].trim())
            }
        } else {
            val match = NUMBERED_LINE.find(line.trim()) ?: continue
            add(match.groupValues[1], match.groupValues[2].trim())
        }
    }
    return parsed
}

fun findBestMatch(input: String, library: List<LibraryExercise>): LibraryExercise? {
    val normalized = input.lowercase().trim()
    if (normalized.isEmpty()) return null
    return library.firstOrNull { it.name.lowercase() == normalized }
        ?: library.firstOrNull { it.name.lowercase().contains(normalized) }
        ?: library.firstOrNull { it.name.isNotBlank() && normalized.contains(it.name.lowercase()) }
}

/** "4*15,12,10,8" → 4 sets; "2*макс" → 2 sets of 15; "3*10 негативы" → notes "negatives". */
fun parseRepsInfo(info: String): List<ParsedSet> {
    val sets = mutableListOf<ParsedSet>()
    for (match in REPS_PATTERN.findAll(info)) {
        val count = match.groupValues[1].toInt()
        val repsValues = match.groupValues[2].split(",").map {
            val value = it.trim()
            if (value.equals("макс", ignoreCase = true)) MAX_REPS_PLACEHOLDER else value.toInt()
        }
        val modifier = match.groups[3]?.value
        val negatives = modifier?.lowercase()?.contains("негатив") == true
        repeat(count) { i ->
            sets += ParsedSet(
                reps = repsValues.getOrElse(i) { repsValues.last() },
                notes = if (negatives) "negatives" else "",
            )
        }
    }
    return sets.ifEmpty { listOf(ParsedSet()) }
}
