package app.simplifymy.gallery.feature.about

internal const val SCOPE_CHANNELS = 4
internal const val SCOPE_WIDTH = 48

internal enum class Wave { Sine, Triangle, Square, Sawtooth }

internal enum class NoiseFilter { LowPass, HighPass, BandPass }

internal interface EggSound {
    val energy: Float
    val beat: Float
    val muted: Boolean
    val levels: FloatArray
    val flashes: FloatArray
    val scopes: FloatArray
    val order: Int
    val orderCount: Int
    val pattern: Int
    val row: Int
    val bpm: Int

    fun tone(wave: Wave, volume: Float, vararg sweep: Float)
    fun noise(filter: NoiseFilter, fromHz: Float, toHz: Float, seconds: Float, volume: Float)
    fun quack(pitch: Float, times: Int)
}

internal class EggTexts(
    val scroll: String,
    val song: String,
    val bonks: List<String>,
    val quacks: List<String>,
    val blasterIncoming: String,
    val plugAwakens: String,
    val spaghettified: String,
    val doubleBlaster: String,
    val drainCleared: String,
    val popped: String,
    val ducklings: String,
    val bathPlug: String,
    val muted: String,
    val tapToSqueak: String,
)
