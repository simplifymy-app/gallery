package app.simplifymy.gallery.feature.media

import app.simplifymy.gallery.core.model.MediaFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class PickFilterTest {

    @Test
    fun imageTypesPickImages() {
        assertEquals(MediaFilter.Images, pickFilter(listOf("image/*")))
        assertEquals(MediaFilter.Images, pickFilter(listOf("image/jpeg", "image/png")))
        assertEquals(MediaFilter.Images, pickFilter(listOf("vnd.android.cursor.dir/image")))
    }

    @Test
    fun videoTypesPickVideos() {
        assertEquals(MediaFilter.Videos, pickFilter(listOf("video/*")))
        assertEquals(MediaFilter.Videos, pickFilter(listOf("vnd.android.cursor.dir/video")))
    }

    @Test
    fun mixedOrUnknownTypesPickEverything() {
        assertEquals(MediaFilter.All, pickFilter(listOf("image/*", "video/*")))
        assertEquals(MediaFilter.All, pickFilter(listOf("*/*")))
        assertEquals(MediaFilter.All, pickFilter(emptyList()))
    }
}
