package app.simplifymy.gallery.core.model

import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.TemporalAccessor
import java.util.Locale

enum class DateFormat(private val pattern: String?) {
    Device(null),
    IsoDashes("yyyy-MM-dd"),
    IsoSlashes("yyyy/MM/dd"),
    DayDots("dd.MM.yyyy"),
    DaySlashes("dd/MM/yyyy"),
    MonthSlashes("MM/dd/yyyy"),
    ;

    fun format(date: TemporalAccessor, locale: Locale, deviceStyle: FormatStyle = FormatStyle.LONG): String =
        (pattern?.let { DateTimeFormatter.ofPattern(it, Locale.ROOT) }
            ?: DateTimeFormatter.ofLocalizedDate(deviceStyle).withLocale(locale)).format(date)
}
