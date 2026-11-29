package app.simplifymy.gallery.feature.editor

const val LUT_SIZE = 33

fun lutCube(grade: PhotoGrade, size: Int = LUT_SIZE): Array<Array<IntArray>> {
    val last = size - 1
    val pixels = IntArray(size * size * size) { index ->
        val red = index / (size * size) * 255 / last
        val green = index / size % size * 255 / last
        val blue = index % size * 255 / last
        OPAQUE or (red shl 16) or (green shl 8) or blue
    }
    grade.apply(pixels)
    return Array(size) { red ->
        Array(size) { green -> pixels.copyOfRange((red * size + green) * size, (red * size + green + 1) * size) }
    }
}

private const val OPAQUE = 0xFF shl 24
