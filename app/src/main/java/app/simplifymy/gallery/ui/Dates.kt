package app.simplifymy.gallery.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.simplifymy.gallery.core.model.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAccessor
import java.util.Date

val LocalDateFormat = staticCompositionLocalOf { DateFormat.Device }

@Composable
fun dateLabel(date: TemporalAccessor): String =
    LocalDateFormat.current.format(date, LocalConfiguration.current.locales[0])

@Composable
fun timeLabel(moment: ZonedDateTime): String =
    android.text.format.DateFormat.getTimeFormat(LocalContext.current).format(Date.from(moment.toInstant()))

fun Long.toZoned(): ZonedDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault())
