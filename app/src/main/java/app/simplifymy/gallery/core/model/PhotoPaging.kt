package app.simplifymy.gallery.core.model

import androidx.annotation.StringRes
import app.simplifymy.gallery.R

enum class PhotoPaging(@StringRes val labelRes: Int, val swipes: Boolean, val taps: Boolean) {
    Swipe(R.string.paging_swipe, swipes = true, taps = false),
    Tap(R.string.paging_tap, swipes = false, taps = true),
    Both(R.string.paging_both, swipes = true, taps = true),
}
