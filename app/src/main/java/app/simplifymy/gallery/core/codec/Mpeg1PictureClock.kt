package app.simplifymy.gallery.core.codec

internal class Mpeg1PictureClock {

    var frameRateCode = 0

    private var groupStartUs: Double? = null
    private var highestInGroup = -1
    private var lastInGroup = 0

    fun startGroup() {
        groupStartUs = groupStartUs?.plus((highestInGroup + 1) * frameUs())
        highestInGroup = -1
        lastInGroup = 0
    }

    fun timeOf(displayIndex: Int, givenUs: Long?): Long? {
        if (displayIndex + INDEX_RANGE / 2 < lastInGroup) {
            groupStartUs = groupStartUs?.plus(INDEX_RANGE * frameUs())
            highestInGroup = -1
        }
        lastInGroup = displayIndex
        highestInGroup = maxOf(highestInGroup, displayIndex)
        if (givenUs != null) groupStartUs = givenUs - displayIndex * frameUs()
        return groupStartUs?.let { Math.round(it + displayIndex * frameUs()) }
    }

    fun reset() {
        groupStartUs = null
        highestInGroup = -1
        lastInGroup = 0
    }

    private fun frameUs(): Double = 1_000_000 / (FRAME_RATES.getOrNull(frameRateCode - 1) ?: DEFAULT_RATE)
}

private const val INDEX_RANGE = 1024
private const val DEFAULT_RATE = 25.0
private val FRAME_RATES = listOf(24_000 / 1001.0, 24.0, 25.0, 30_000 / 1001.0, 30.0, 50.0, 60_000 / 1001.0, 60.0)
