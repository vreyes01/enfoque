package app.enfoque

import android.content.Context

data class Preset(
    val name: String,
    val desc: String,
    val mode: ToneEngine.Mode,
    val beat: Float,
    val carrier: Float,
    val noise: ToneEngine.Noise = ToneEngine.Noise.NONE,
    val noiseLevel: Int = 0
)

object Presets {
    val all = listOf(
        Preset("Hiperfoco · Gamma 40 Hz", "Máxima activación. Pulsos isocrónicos, sirven con parlante.",
            ToneEngine.Mode.ISOCHRONIC, 40f, 250f),
        Preset("Foco profundo · Beta 18 Hz", "Trabajo analítico, programar, resolver problemas.",
            ToneEngine.Mode.BINAURAL, 18f, 200f),
        Preset("Atención sostenida · 14 Hz", "Concentración estable sin tensión (zona SMR).",
            ToneEngine.Mode.BINAURAL, 14f, 200f),
        Preset("Estudio · Alfa 10 Hz", "Lectura y aprendizaje en calma.",
            ToneEngine.Mode.BINAURAL, 10f, 180f),
        Preset("Creatividad · Theta 6 Hz", "Ideas, escritura, lluvia de ideas.",
            ToneEngine.Mode.BINAURAL, 6f, 150f),
        Preset("Calma · Alfa 8 Hz", "Bajar el estrés antes de empezar.",
            ToneEngine.Mode.BINAURAL, 8f, 150f),
        Preset("Ruido marrón · Bloqueo", "Solo ruido grave para tapar distracciones.",
            ToneEngine.Mode.NOISE_ONLY, 10f, 200f, ToneEngine.Noise.BROWN, 70),
        Preset("Sueño · Delta 2 Hz", "Para dormirte (usa el temporizador).",
            ToneEngine.Mode.BINAURAL, 2f, 120f)
    )
}

class Cfg(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    var preset: Int
        get() = sp.getInt("preset", 1)
        set(v) { sp.edit().putInt("preset", v).apply() }
    var mode: Int
        get() = sp.getInt("mode", ToneEngine.Mode.BINAURAL.ordinal)
        set(v) { sp.edit().putInt("mode", v).apply() }
    var beat: Float
        get() = sp.getFloat("beat", 18f)
        set(v) { sp.edit().putFloat("beat", v).apply() }
    var carrier: Float
        get() = sp.getFloat("carrier", 200f)
        set(v) { sp.edit().putFloat("carrier", v).apply() }
    var noise: Int
        get() = sp.getInt("noise", 0)
        set(v) { sp.edit().putInt("noise", v).apply() }
    var noiseLevel: Int
        get() = sp.getInt("noiseLevel", 0)
        set(v) { sp.edit().putInt("noiseLevel", v).apply() }
    var volume: Int
        get() = sp.getInt("volume", 35)
        set(v) { sp.edit().putInt("volume", v.coerceIn(0, 100)).apply() }
    var timerMin: Int
        get() = sp.getInt("timerMin", 0)
        set(v) { sp.edit().putInt("timerMin", v).apply() }
}
