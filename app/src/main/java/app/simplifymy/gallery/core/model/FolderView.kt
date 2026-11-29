package app.simplifymy.gallery.core.model

import app.simplifymy.gallery.core.settings.GallerySettings

val FOLDER_COLUMN_RANGE = 2..6
val MEDIA_COLUMN_RANGE = 2..8

data class FolderView(val sorting: Sorting? = null, val grouping: Grouping? = null, val columns: Int? = null) {
    val custom: Boolean get() = sorting != null || grouping != null || columns != null
}

fun GallerySettings.with(view: FolderView): GallerySettings = copy(
    sorting = view.sorting ?: sorting,
    grouping = view.grouping ?: grouping,
    mediaColumns = view.columns ?: mediaColumns,
)
