package ca.saboor.larpdot.service

import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WorldClockLocaleTest {
    private val clock = WorldClockInfo(
        ZonedDateTime.parse("2026-12-31T20:10Z"), ZoneId.of("Asia/Kathmandu"), use24Hour = true,
    )

    @Test fun theClockHonorsTheLocalesNumberingSystemOnEitherSideOfMidnight() {
        val arabic = Locale.forLanguageTag("ar-EG-u-nu-arab")
        val persian = Locale.forLanguageTag("fa-IR-u-nu-arabext")
        assertEquals("٢٠:١٠", clock.time(clock.local, arabic))
        assertEquals("٠١:٥٥", clock.time(clock.remote, arabic))
        assertEquals("۰۱:۵۵", clock.time(clock.remote, persian))
        assertEquals("01:55", clock.time(clock.remote, Locale.forLanguageTag("ar-EG-u-nu-latn")))
    }

    @Test fun twelveHourTimesKeepTheLocalizedDayPeriodAndClockDigits() {
        val twelve = clock.copy(use24Hour = false)
        val arabic = Locale.forLanguageTag("ar-EG-u-nu-arab")
        assertEquals("٨:١٠ م", twelve.time(twelve.local, arabic))
        assertEquals("١:٥٥ ص", twelve.time(twelve.remote, arabic))
    }

    @Test fun theCompactAndExpandedTimesUseTheSameLocalePattern() {
        val twelve = clock.copy(use24Hour = false)
        for ((locale, pattern, expected) in listOf(
            Triple(Locale.KOREA, "a h:mm", "오전 1:55"),
            Triple(Locale.TAIWAN, "ah:mm", "上午1:55"),
            Triple(Locale.forLanguageTag("fi-FI"), "H.mm", "1.55"),
            Triple(Locale.CANADA_FRENCH, "HH 'h' mm", "01 h 55"),
        )) {
            val comparison = if ('a' in pattern) twelve else clock
            assertEquals(expected, comparison.time(comparison.remote, locale, pattern))
            assertEquals(expected, worldClockGlance(comparison, locale, pattern).shortCriticalText)
        }
    }

    @Test fun theDateUsesEachCitysDayAcrossNewYearAndLeapDay() {
        val japanese = "M月d日(EEE)"
        assertEquals("12月31日(木)", clock.date(clock.local, Locale.JAPAN, japanese))
        assertEquals("1月1日(金)", clock.date(clock.remote, Locale.JAPAN, japanese))
        val leap = clock.copy(local = ZonedDateTime.parse("2028-03-01T00:05Z"), zone = ZoneId.of("America/St_Johns"))
        assertEquals("3月1日(水)", leap.date(leap.local, Locale.JAPAN, japanese))
        assertEquals("2月29日(火)", leap.date(leap.remote, Locale.JAPAN, japanese))
        assertEquals("٢٩/٠٢", leap.date(leap.remote, Locale.forLanguageTag("ar-EG-u-nu-arab"), "dd/MM"))
    }

    @Test fun aTwelveHourPatternWithoutADayPeriodCannotMakeMorningAndEveningIdentical() {
        val locale = Locale.forLanguageTag("fr-CM")
        val twelve = clock.copy(use24Hour = false)
        val morning = twelve.time(twelve.remote, locale, "h:mm")
        val afternoon = twelve.time(twelve.shifted(12).remote, locale, "h:mm")
        assertNotEquals(morning, afternoon)
    }

    @Test fun unsupportedPlatformSymbolsDoNotBlankTheClockOrChangeTheHourCycle() {
        val arabic = Locale.forLanguageTag("ar-EG-u-nu-arab")
        assertEquals("٠١:٥٥", clock.time(clock.remote, arabic, "#HH:mm"))
        assertEquals("١:٥٥ ص", clock.copy(use24Hour = false).time(clock.remote, arabic, "#h:mm a"))
        assertEquals("Fri, Jan 1", clock.date(clock.remote, Locale.US, "EEE #MMM d"))
    }
}
