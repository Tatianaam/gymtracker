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

private val URL = Regex("""\(?\s*(https?://[^\s)]+)\s*\)?""")
private val LINE_PREFIX = Regex("""^\s*(?:\d+\s*[.)]|[-–—•·*])\s*""")
private val TIMES = Regex("""(\d)\s*[×xхXХ]\s*(?=\d|макс)""", RegexOption.IGNORE_CASE)
private val FIRST_SETS = Regex("""\d+\s*\*""")
private val NAME_TRAILING_JUNK = Regex("""[\s—–\-:,.]+$""")
private val LEADING_JUNK = Regex("""^[.\-–—•\s]+""")
private val REPS_VALUE = """(?:\d+(?:\s*[–—-]\s*\d+)?|макс)"""
private val REPS_PATTERN = Regex(
    """(\d+)\s*\*\s*($REPS_VALUE(?:\s*,\s*$REPS_VALUE)*)\.?(?:\s+([^\d,]+?))?(?=\s+\d+\s*\*|$|,)""",
    RegexOption.IGNORE_CASE,
)
private val RANGE = Regex("""(\d+)\s*[–—-]\s*(\d+)""")

/** Reps value used for "макс" (max). */
const val MAX_REPS_PLACEHOLDER = 15

/**
 * Parses a trainer message. Lines without sets×reps (day titles, cardio, warm-up) are ignored.
 * Supported forms:
 *
 *     1. Подтягивания на резинке (https://t.me/c/1/33) — 4×10–12
 *     2. Отжимания от пола (https://t.me/c/1/133) — 4×макс.
 *     3. Жим гантелей сидя 4*15,12,12,12
 *     4. Сет:
 *      • Разведение ног (https://t.me/c/1/90) — 4×20.
 *     Сет: тяга кантов к груди 4*15 + жим 3*10
 *
 * Exercises are matched to the library by their Telegram link first, then by name.
 */
fun parseTrainerMessage(text: String, library: List<LibraryExercise>): List<ParsedTrainerExercise> {
    val parsed = mutableListOf<ParsedTrainerExercise>()
    for (rawLine in text.lines()) {
        val line = rawLine.replace(LINE_PREFIX, "").trim()
        if (line.isEmpty()) continue
        if (line.contains("Сет:") && line.contains("+")) {
            line.substringAfter("Сет:").split("+").forEach { part ->
                parseExerciseLine(part, library)?.let { parsed += it }
            }
        } else {
            parseExerciseLine(line, library)?.let { parsed += it }
        }
    }
    return parsed
}

private fun parseExerciseLine(rawLine: String, library: List<LibraryExercise>): ParsedTrainerExercise? {
    val url = URL.find(rawLine)?.groupValues?.get(1)?.let(::cleanUrl)
    val line = rawLine.replace(URL, " ").replace(TIMES, "$1*").trim()
    val setsStart = FIRST_SETS.find(line) ?: return null
    if (setsStart.range.first == 0) return null
    val name = line.substring(0, setsStart.range.first)
        .replace(NAME_TRAILING_JUNK, "")
        .replace(LEADING_JUNK, "")
        .trim()
    if (name.isEmpty()) return null
    val repsInfo = line.substring(setsStart.range.first).trim()
    val sets = parseRepsInfo(repsInfo)
    val found = findBestMatch(name, library, url)
    return if (found != null) {
        ParsedTrainerExercise(found.id, found.name, found.url.ifBlank { url.orEmpty() }, sets, false, name, repsInfo)
    } else {
        ParsedTrainerExercise(null, name, url.orEmpty(), sets, true, name, repsInfo)
    }
}

/** Removes tracking parameters such as ?utm_source=… from a link. */
fun cleanUrl(url: String): String = url.substringBefore('?').substringBefore('#').trimEnd('/', '.', ',')

private fun urlKey(url: String): String =
    cleanUrl(url.trim().lowercase()).removePrefix("https://").removePrefix("http://").removePrefix("www.")

private fun nameKey(name: String): String = name.lowercase().replace('ё', 'е').replace(Regex("\\s+"), " ").trim()

fun findBestMatch(input: String, library: List<LibraryExercise>, url: String? = null): LibraryExercise? {
    if (!url.isNullOrBlank()) {
        val key = urlKey(url)
        library.firstOrNull { it.url.isNotBlank() && urlKey(it.url) == key }?.let { return it }
    }
    val normalized = nameKey(input)
    if (normalized.isEmpty()) return null
    return library.firstOrNull { nameKey(it.name) == normalized }
        ?: library.firstOrNull { nameKey(it.name).contains(normalized) }
        ?: library.firstOrNull { it.name.isNotBlank() && normalized.contains(nameKey(it.name)) }
}

/**
 * "4*15,12,10,8" → 4 sets; "2*макс" → 2 sets of 15; "3*10 негативы" → notes "negatives";
 * "4*10–12" → 4 sets of 12 with the range "10–12" kept in the notes.
 */
fun parseRepsInfo(info: String): List<ParsedSet> {
    val sets = mutableListOf<ParsedSet>()
    val normalized = info.replace(TIMES, "$1*").trim().trimEnd('.').trim()
    for (match in REPS_PATTERN.findAll(normalized)) {
        val count = match.groupValues[1].toInt()
        val values = match.groupValues[2].split(",").map { it.trim() }
        val modifier = match.groups[3]?.value
        val negatives = modifier?.lowercase()?.contains("негатив") == true
        repeat(count) { i ->
            val value = values.getOrElse(i) { values.last() }
            val range = RANGE.matchEntire(value)
            val reps = when {
                value.equals("макс", ignoreCase = true) -> MAX_REPS_PLACEHOLDER
                range != null -> range.groupValues[2].toInt()
                else -> value.toInt()
            }
            val notes = listOfNotNull(
                range?.let { "${it.groupValues[1]}–${it.groupValues[2]} reps" },
                if (value.equals("макс", ignoreCase = true)) "max" else null,
                if (negatives) "negatives" else null,
            ).joinToString(", ")
            sets += ParsedSet(reps = reps, notes = notes)
        }
    }
    return sets.ifEmpty { listOf(ParsedSet()) }
}
