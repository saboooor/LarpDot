package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind

internal object NavigationApproach {
    private const val GROUPED = """\p{Nd}{1,3}(?:[,\u066C]\p{Nd}{3})+"""
    private const val NUMBER = """($GROUPED|\p{Nd}+(?:[.,\u066B]\p{Nd}+)?)"""
    private const val UNIT = """(kilometers?|kilometres?|km|meters?|metres?|miles?|mi|feet|foot|ft|yards?|yd|m)"""
    private val leading = Regex("""^(?:in\s+)?$NUMBER\s*$UNIT\b[\s,:·•–-]*(.*)$""", RegexOption.IGNORE_CASE)
    private val trailing = Regex("""^(.+?)\s+in\s+$NUMBER\s*$UNIT\b[.!]?$""", RegexOption.IGNORE_CASE)
    private val maneuver = Regex("""\b(turn|take|keep|exit|merge|continue|head|bear|roundabout|destination|onto)\b""", RegexOption.IGNORE_CASE)
    private val summary = Regex("""\b(eta|remaining|arrival|arrive|trip|route overview|minutes?|min)\b|[•·]|\d:\d""", RegexOption.IGNORE_CASE)
    private val thousands = Regex(GROUPED)
    private val digit = Regex("""\p{Nd}""")

    private fun turn(name: String, number: String, unit: String): Pair<String, Double>? {
        // Android's digit matcher accepts localized digits. Double parsing requires ASCII.
        val decimal = if (thousands.matches(number)) {
            number.replace(",", "").replace("\u066C", "")
        } else {
            number.replace(',', '.').replace('\u066B', '.')
        }
        val ascii = if (decimal.all { it.code < 128 }) decimal else digit.replace(decimal) {
            Character.digit(it.value.codePointAt(0), 10).toString()
        }
        val factor = when (unit.lowercase().first()) {
            'k' -> 1000.0
            'f' -> 0.3048
            'y' -> 0.9144
            else -> if (unit.startsWith("mi", ignoreCase = true)) 1609.344 else 1.0
        }
        val meters = (ascii.toDoubleOrNull() ?: return null) * factor
        return if (meters.isFinite()) name.lowercase() to meters else null
    }

    // ETA and trip summaries may contain smaller distances unrelated to the upcoming maneuver.
    fun parse(info: NotificationActivityInfo): Pair<String, Double>? {
        val lines = (listOf(info.title) + info.text.orEmpty().lines()).map(String::trim)
        val instruction = lines.firstOrNull { maneuver.containsMatchIn(it) }
        // A standalone distance in the navigation chip or title is also used with localized street names.
        val direction = instruction ?: lines.firstOrNull {
            it.isNotBlank() && it != info.appName && it.any(Char::isLetter) && !summary.containsMatchIn(it) && !leading.matches(it)
        }
        val chip = leading.matchEntire(info.shortCriticalText.orEmpty().trim())
        if (chip != null && chip.groupValues[3].isEmpty() && direction != null) {
            val name = trailing.matchEntire(direction)?.groupValues?.get(1)
                ?: leading.matchEntire(direction)?.groupValues?.get(3) ?: direction
            return turn(name, chip.groupValues[1], chip.groupValues[2])
        }
        for (line in lines) {
            trailing.matchEntire(line)?.destructured?.let { (name, n, unit) ->
                if (maneuver.containsMatchIn(name)) return turn(name, n, unit)
            }
            leading.matchEntire(line)?.destructured?.let { (n, unit, tail) ->
                val name = if (tail.isBlank()) direction else tail.takeIf { maneuver.containsMatchIn(it) && !summary.containsMatchIn(it) }
                if (name != null) return turn(name.substringBefore(" then "), n, unit)
            }
        }
        return null
    }

    class Tracker {
        private val shown = mutableMapOf<String, String>()

        fun update(active: List<NotificationActivityInfo>, meters: Int): List<NotificationActivityInfo> {
            if (meters <= 0) {
                shown.clear()
                return emptyList()
            }
            shown.keys.retainAll(active.map { it.key }.toSet())
            return active.filter { info ->
                if (info.kind != NotificationActivityKind.NAVIGATION) return@filter false
                val (instruction, distance) = parse(info) ?: return@filter false
                if (distance > meters * 1.5 || shown[info.key] != instruction) shown.remove(info.key)
                if (distance > meters || shown[info.key] == instruction) return@filter false
                shown[info.key] = instruction
                true
            }
        }
    }
}
