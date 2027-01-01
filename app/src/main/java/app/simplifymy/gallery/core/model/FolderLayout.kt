package app.simplifymy.gallery.core.model

import androidx.annotation.StringRes
import app.simplifymy.gallery.R

enum class FolderLayout(@StringRes val labelRes: Int, val columnRange: IntRange) {
    Grid(R.string.section_grid, 1..6),
    List(R.string.folder_layout_list, 1..3),
}
