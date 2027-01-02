package app.simplifymy.gallery.core.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameNameTest {

    @Test
    fun namesTheFrameAfterTheVideoAndTheMoment() {
        assertEquals("VID_1_01-05-040.jpg", frameName("VID_1.mp4", 65_040))
        assertEquals("clip_00-00-000.jpg", frameName("clip", 0))
    }
}
