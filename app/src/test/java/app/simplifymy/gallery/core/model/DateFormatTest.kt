package app.simplifymy.gallery.core.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class DateFormatTest {

    private val date = LocalDate.of(1981, 1, 2)

    @Test
    fun theDeviceFormatFollowsTheLocale() {
        assertEquals("January 2, 1981", DateFormat.Device.format(date, Locale.US))
        assertEquals("2 January 1981", DateFormat.Device.format(date, Locale.UK))
    }

    @Test
    fun aChosenFormatIgnoresTheLocale() {
        val shown = DateFormat.entries.drop(1).map { it.format(date, Locale.forLanguageTag("uk")) }
        assertEquals(listOf("1981-01-02", "1981/01/02", "02.01.1981", "02/01/1981", "01/02/1981"), shown)
    }
}
