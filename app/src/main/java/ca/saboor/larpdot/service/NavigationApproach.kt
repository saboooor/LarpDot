package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind

internal object NavigationApproach {
    private const val SEPARATOR = """[, \u066C]"""
    private const val GROUPED = """\p{Nd}{1,3}(?:$SEPARATOR\p{Nd}{3})++"""
    private const val NUMBER = """($GROUPED|\p{Nd}+(?:[.,\u066B]\p{Nd}+)?)"""
    private const val UNIT = """(kilometers?|kilometres?|km|meters?|metres?|miles?|mi|feet|foot|ft|yards?|yd|m)"""
    private val leading = Regex("""^(?:in\s+)?$NUMBER\s*$UNIT\b[\s,:·•–-]*(.*)$""", RegexOption.IGNORE_CASE)
    private val trailing = Regex("""^(.+?)\s+in\s+$NUMBER\s*$UNIT\b[.!]?$""", RegexOption.IGNORE_CASE)
    private val maneuver = Regex("""\b(turn|take|keep|exit|merge|continue|head|bear|roundabout|destination|onto)\b""", RegexOption.IGNORE_CASE)
    private val summary = Regex("""\b(eta|remaining|arrival|arrive|trip|route overview|minutes?|min)\b|[•·]|\p{Nd}:\p{Nd}""", RegexOption.IGNORE_CASE)
    private val spacing = Regex("""[\s\p{Zs}]+""")
    private val thousands = Regex(GROUPED)
    private val separator = Regex(SEPARATOR)
    private val digit = Regex("""\p{Nd}""")

    private fun turn(name: String, number: String, unit: String): Pair<String, Double>? {
        // Android's digit matcher accepts localized digits. Double parsing requires ASCII.
        val digits = if (number.all { it.code < 128 }) number else digit.replace(number) {
            Character.digit(it.value.codePointAt(0), 10).toString()
        }
        // "0,150 km" is a fraction even though "1,000 m" uses the same separator.
        val ascii = if (!digits.startsWith("0,") && thousands.matches(digits)) {
            separator.replace(digits, "")
        } else {
            digits.replace(',', '.').replace('\u066B', '.')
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

    private fun spaces(text: String) = spacing.replace(text.trim(), " ")

    // A navigation app may repeat a distance in the title, text and chip, or move it
    // between them. Use only the words of the current maneuver to identify the turn.
    fun parse(info: NotificationActivityInfo): Pair<String, Double>? {
        var instruction: String? = null
        var street: String? = null
        var attached: Pair<String, Double>? = null
        var standalone: MatchResult? = null
        for (raw in info.title.lineSequence() + info.text.orEmpty().lineSequence()) {
            val text = spaces(raw)
            val then = text.indexOf(" then ", ignoreCase = true)
            val line = if (then < 0) text else text.take(then).trimEnd(',', ' ')
            val prefix = leading.matchEntire(line)
            val body = prefix?.groupValues?.get(3) ?: line
            if (body.isBlank()) {
                if (standalone == null) standalone = prefix
                continue
            }
            // NotificationActivityState appends the Android subtext after a bullet.
            // Ignore an ETA there without losing the instruction that precedes it.
            val detail = body.substringBefore(" • ")
            val suffix = trailing.matchEntire(detail)
            val name = suffix?.groupValues?.get(1) ?: detail
            if (summary.containsMatchIn(name)) continue
            if (detail != body && name.equals("destination", ignoreCase = true)) continue
            if (!maneuver.containsMatchIn(name)) {
                // A standalone distance can be paired with a localized street name.
                if (street == null && prefix == null && suffix == null && detail == body &&
                    name != info.appName && name.any(Char::isLetter)) {
                    street = name
                }
                continue
            }
            if (instruction == null) instruction = name
            if (attached == null) {
                attached = when {
                    suffix != null -> turn(name, suffix.groupValues[2], suffix.groupValues[3])
                    prefix != null -> turn(name, prefix.groupValues[1], prefix.groupValues[2])
                    else -> null
                }
            }
        }
        val direction = attached?.first ?: instruction ?: street ?: return null
        val chip = leading.matchEntire(spaces(info.shortCriticalText.orEmpty()))
        if (chip != null && chip.groupValues[3].isEmpty()) return turn(direction, chip.groupValues[1], chip.groupValues[2])
        return attached ?: standalone?.let { turn(direction, it.groupValues[1], it.groupValues[2]) }
    }

    class Tracker {
        private val shown = mutableMapOf<String, String>()

        fun update(active: List<NotificationActivityInfo>, meters: Int): List<NotificationActivityInfo> {
            if (meters <= 0) {
                shown.clear()
                return emptyList()
            }
            val navigation = active.filter { it.kind == NotificationActivityKind.NAVIGATION }
            shown.keys.retainAll(navigation.map { it.key }.toSet())
            return navigation.filter { info ->
                val (instruction, distance) = parse(info) ?: return@filter false
                if (distance > meters * 1.5 || shown[info.key] != instruction) shown.remove(info.key)
                if (distance > meters || shown[info.key] == instruction) return@filter false
                shown[info.key] = instruction
                true
            }
        }
    }
}
