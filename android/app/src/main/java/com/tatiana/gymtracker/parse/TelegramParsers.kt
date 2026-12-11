package com.tatiana.gymtracker.parse

/** A set as written in a trainer message. */
data class ParsedSet(
    val weight: Double = 0.0,
    val reps: Int = 0,
    val duration: Int = 0,
    val notes: String = "",
    /** What the trainer asked for when it isn't a single number: "10–12" or "max". */
    val target: String = "",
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
    /** For an unmatched exercise: a library exercise it is probably the same as ("Did you mean…?"). */
    val suggestion: LibraryExercise? = null,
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
        .replaceFirstChar { it.uppercase() }
    if (name.isEmpty()) return null
    val repsInfo = line.substring(setsStart.range.first).trim()
    val sets = parseRepsInfo(repsInfo)
    val found = findBestMatch(name, library, url)
    return if (found != null) {
        ParsedTrainerExercise(found.id, found.name, found.url.ifBlank { url.orEmpty() }, sets, false, name, repsInfo)
    } else {
        ParsedTrainerExercise(null, name, url.orEmpty(), sets, true, name, repsInfo, suggestion = findSuggestion(name, library))
    }
}

/** Removes tracking parameters such as ?utm_source=… from a link. */
fun cleanUrl(url: String): String = url.substringBefore('?').substringBefore('#').trimEnd('/', '.', ',')

private fun urlKey(url: String): String =
    cleanUrl(url.trim().lowercase()).removePrefix("https://").removePrefix("http://").removePrefix("www.")

/** Lowercase, ё→е, without ь/ъ and punctuation, single spaces. */
fun nameKey(name: String): String = name.lowercase()
    .replace('ё', 'е')
    .replace(Regex("[ьъ]"), "")
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
    .trim()

private fun words(key: String): Set<String> = key.split(' ').filter { it.isNotEmpty() }.toSet()

/** Edit distance between two strings. */
fun levenshtein(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val current = IntArray(b.length + 1)
        current[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
        }
        previous = current
    }
    return previous[b.length]
}

/** How many typos still count as the same name. */
private fun typoAllowance(length: Int): Int = when {
    length >= 12 -> 2
    length >= 5 -> 1
    else -> 0
}

/**
 * Automatic match: same Telegram link, or the same name allowing for case, ё/е, ь/ъ and
 * small typos ("Подтяивания" = "Подтягивания", "смитте" = "Смите").
 */
fun findBestMatch(input: String, library: List<LibraryExercise>, url: String? = null): LibraryExercise? {
    if (!url.isNullOrBlank()) {
        val key = urlKey(url)
        library.firstOrNull { it.url.isNotBlank() && urlKey(it.url) == key }?.let { return it }
    }
    val normalized = nameKey(input)
    if (normalized.isEmpty()) return null
    library.firstOrNull { nameKey(it.name) == normalized }?.let { return it }
    return library
        .map { it to levenshtein(nameKey(it.name), normalized) }
        .filter { (_, distance) -> distance <= typoAllowance(normalized.length) }
        .minByOrNull { (_, distance) -> distance }
        ?.first
}

/**
 * A likely match to confirm by hand: one name's words are all in the other
 * ("Жим в Хаммере" / "Жим от груди в Хаммере"), allowing a typo per word.
 */
fun findSuggestion(input: String, library: List<LibraryExercise>): LibraryExercise? {
    val inputWords = words(nameKey(input))
    if (inputWords.isEmpty()) return null
    fun contains(longer: Set<String>, shorter: Set<String>) = shorter.all { word ->
        longer.any { it == word || (word.length >= 5 && levenshtein(it, word) <= 1) }
    }
    return library
        .filter { lib ->
            val libWords = words(nameKey(lib.name))
            libWords.isNotEmpty() && (contains(libWords, inputWords) || contains(inputWords, libWords))
        }
        .minByOrNull { kotlin.math.abs(words(nameKey(it.name)).size - inputWords.size) }
}

private val DOT_BETWEEN_NUMBERS = Regex("""(\d)\.(\d)""")
private val NEGATIVES = Regex("""негатив\p{L}*""", RegexOption.IGNORE_CASE)

/**
 * "4*15,12,10,8" → 4 sets; "2*макс" → 2 sets with target "max" and empty reps;
 * "4*10–12" → 4 sets of 12 with target "10–12"; "3*10 негативы (с утяжелителями)" →
 * notes "negatives, с утяжелителями".
 */
fun parseRepsInfo(info: String): List<ParsedSet> {
    val sets = mutableListOf<ParsedSet>()
    val normalized = info.replace(TIMES, "$1*")
        .replace(DOT_BETWEEN_NUMBERS, "$1,$2")
        .trim().trimEnd('.').trim()
    for (match in REPS_PATTERN.findAll(normalized)) {
        val count = match.groupValues[1].toInt()
        val values = match.groupValues[2].split(",").map { it.trim() }
        val notes = commentNotes(match.groups[3]?.value)
        repeat(count) { i ->
            val value = values.getOrElse(i) { values.last() }
            val range = RANGE.matchEntire(value)
            val isMax = value.equals("макс", ignoreCase = true)
            sets += ParsedSet(
                reps = when {
                    isMax -> 0
                    range != null -> range.groupValues[2].toInt()
                    else -> value.toInt()
                },
                notes = notes,
                target = when {
                    isMax -> "max"
                    range != null -> "${range.groupValues[1]}–${range.groupValues[2]}"
                    else -> ""
                },
            )
        }
    }
    return sets.ifEmpty { listOf(ParsedSet()) }
}

/** Trainer's comment after the sets → notes. "негативы" becomes "negatives". */
private fun commentNotes(comment: String?): String {
    if (comment.isNullOrBlank()) return ""
    val negatives = NEGATIVES.containsMatchIn(comment)
    val rest = comment.replace(NEGATIVES, " ")
        .replace(Regex("""[()\[\]]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim(' ', ',', '.', ';', '-', '–', '—')
    return listOfNotNull(if (negatives) "negatives" else null, rest.ifEmpty { null }).joinToString(", ")
}
