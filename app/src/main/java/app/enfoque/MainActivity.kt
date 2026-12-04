package app.enfoque

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val BG = 0xFF0E1116.toInt()
    private val CARD = 0xFF181C24.toInt()
    private val CARD_SEL = 0xFF173A33.toInt()
    private val ACCENT = 0xFF4DE0B5.toInt()
    private val TXT = 0xFFEAF0F6.toInt()
    private val SUB = 0xFF8B97A8.toInt()
    private val DANGER = 0xFFFF6B6B.toInt()

    private lateinit var cfg: Cfg
    private val ui = Handler(Looper.getMainLooper())
    private var updating = false

    private lateinit var playBtn: TextView
    private lateinit var statusTv: TextView
    private lateinit var volSeek: SeekBar
    private lateinit var volTv: TextView
    private lateinit var beatSeek: SeekBar
    private lateinit var beatTv: TextView
    private lateinit var carSeek: SeekBar
    private lateinit var carTv: TextView
    private lateinit var noiseSeek: SeekBar
    private lateinit var noiseTv: TextView
    private lateinit var modeHint: TextView
    private lateinit var timerTv: TextView
    private val presetViews = mutableListOf<LinearLayout>()
    private val modeViews = mutableListOf<TextView>()
    private val noiseViews = mutableListOf<TextView>()
    private val timerViews = mutableListOf<TextView>()
    private val timerValues = listOf(0, 15, 30, 60, 90)

    private val ticker = object : Runnable {
        override fun run() {
            refreshState()
            ui.postDelayed(this, 1000)
        }
    }

    // ---------- helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun bg(color: Int, radius: Int, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun tv(text: String, sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun section(parent: LinearLayout, title: String) {
        val t = tv(title.uppercase(), 12f, SUB, true)
        t.letterSpacing = 0.1f
        parent.addView(t, lp(top = 26, bottom = 8))
    }

    private fun lp(top: Int = 0, bottom: Int = 0, w: Int = LinearLayout.LayoutParams.MATCH_PARENT) =
        LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(top); bottomMargin = dp(bottom)
        }

    private fun styleSeek(s: SeekBar) {
        s.progressTintList = ColorStateList.valueOf(ACCENT)
        s.thumbTintList = ColorStateList.valueOf(ACCENT)
        s.progressBackgroundTintList = ColorStateList.valueOf(0xFF2C3340.toInt())
    }

    private fun seekRow(parent: LinearLayout, label: String, max: Int, onChange: (Int) -> Unit):
            Pair<SeekBar, TextView> {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val l = tv(label, 14f, TXT)
        val v = tv("", 14f, ACCENT, true).apply { gravity = Gravity.END }
        row.addView(l, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(v)
        parent.addView(row, lp(top = 6))
        val s = SeekBar(this).apply { this.max = max }
        styleSeek(s)
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser && !updating) onChange(p)
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        parent.addView(s, lp())
        return Pair(s, v)
    }

    private fun chipRow(parent: LinearLayout, labels: List<String>, out: MutableList<TextView>, onClick: (Int) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        labels.forEachIndexed { i, label ->
            val c = tv(label, 13f, TXT, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(11), dp(6), dp(11))
                setOnClickListener { onClick(i) }
            }
            out.add(c)
            row.addView(c, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = if (i < labels.size - 1) dp(6) else 0
            })
        }
        parent.addView(row, lp())
    }

    private fun styleChip(c: TextView, selected: Boolean) {
        c.background = if (selected) bg(CARD_SEL, 12, ACCENT) else bg(CARD, 12)
        c.setTextColor(if (selected) ACCENT else TXT)
    }

    // ---------- ciclo de vida ----------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Cfg(this)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        buildUi()
        refreshAll()
    }

    override fun onStart() {
        super.onStart()
        FocusService.listener = { refreshAll() }
        ui.post(ticker)
        refreshAll()
    }

    override fun onStop() {
        FocusService.listener = null
        ui.removeCallbacks(ticker)
        super.onStop()
    }

    // ---------- UI ----------
    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(40))
        }
        val scroll = ScrollView(this).apply { setBackgroundColor(BG); isFillViewport = true; addView(root) }
        setContentView(scroll)

        root.addView(tv("Enfoque", 30f, TXT, true))
        root.addView(
            tv("Frecuencias para concentrarte. Suenan de fondo mientras escuchas tu música o usas otras apps.", 14f, SUB),
            lp(top = 4)
        )

        // Botón principal
        playBtn = tv("", 18f, BG, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setOnClickListener { onPlayClicked() }
        }
        root.addView(playBtn, lp(top = 22))
        statusTv = tv("", 13f, SUB).apply { gravity = Gravity.CENTER }
        root.addView(statusTv, lp(top = 8))

        // Volumen
        section(root, "Volumen de las ondas")
        val v = seekRow(root, "Volumen", 100) {
            cfg.volume = it
            push()
            refreshAll()
        }
        volSeek = v.first; volTv = v.second
        root.addView(tv("Solo cambia estas ondas; el volumen de tu música no se toca. También puedes ajustarlo desde la notificación.", 12f, SUB), lp(top = 2))

        // Presets
        section(root, "Para qué lo necesitas")
        Presets.all.forEachIndexed { i, p ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(13), dp(16), dp(13))
                setOnClickListener { selectPreset(i) }
            }
            card.addView(tv(p.name, 15f, TXT, true))
            card.addView(tv(p.desc, 12.5f, SUB), lp(top = 2))
            presetViews.add(card)
            root.addView(card, lp(bottom = 8))
        }

        // Tipo de onda
        section(root, "Tipo de onda")
        chipRow(root, listOf("Binaural", "Isocrónico", "Monoaural", "Solo ruido"), modeViews) { i ->
            cfg.mode = i
            cfg.preset = -1
            if (i == ToneEngine.Mode.NOISE_ONLY.ordinal && cfg.noise == 0) {
                cfg.noise = ToneEngine.Noise.BROWN.ordinal
                cfg.noiseLevel = 70
            }
            push(); refreshAll()
        }
        modeHint = tv("", 12.5f, SUB)
        root.addView(modeHint, lp(top = 8))

        // Ajuste fino
        section(root, "Ajuste fino")
        val b = seekRow(root, "Frecuencia objetivo", 118) {
            cfg.beat = 1f + it * 0.5f; cfg.preset = -1; push(); refreshAll()
        }
        beatSeek = b.first; beatTv = b.second
        val c = seekRow(root, "Tono base (portadora)", 80) {
            cfg.carrier = 100f + it * 5f; cfg.preset = -1; push(); refreshAll()
        }
        carSeek = c.first; carTv = c.second

        // Ruido
        section(root, "Ruido de fondo")
        chipRow(root, listOf("Ninguno", "Marrón", "Rosa", "Blanco"), noiseViews) { i ->
            cfg.noise = i
            if (i != 0 && cfg.noiseLevel == 0) cfg.noiseLevel = 40
            cfg.preset = -1
            push(); refreshAll()
        }
        val n = seekRow(root, "Nivel del ruido", 100) {
            cfg.noiseLevel = it; cfg.preset = -1; push(); refreshAll()
        }
        noiseSeek = n.first; noiseTv = n.second

        // Temporizador
        section(root, "Apagar automáticamente")
        chipRow(root, listOf("No", "15 min", "30 min", "1 h", "90 min"), timerViews) { i ->
            cfg.timerMin = timerValues[i]
            push(); refreshAll()
        }
        timerTv = tv("", 12.5f, SUB)
        root.addView(timerTv, lp(top = 8))

        root.addView(
            tv(
                "Los efectos varían de persona a persona y la evidencia científica es todavía limitada: " +
                        "pruébalo y quédate con lo que te funcione. Si tienes epilepsia u otra condición " +
                        "neurológica, consulta antes con tu médico. Mantén el volumen bajo.",
                11.5f, SUB
            ), lp(top = 30)
        )
    }

    private fun selectPreset(i: Int) {
        val p = Presets.all[i]
        cfg.preset = i
        cfg.mode = p.mode.ordinal
        cfg.beat = p.beat
        cfg.carrier = p.carrier
        cfg.noise = p.noise.ordinal
        cfg.noiseLevel = p.noiseLevel
        push(); refreshAll()
    }

    private fun push() {
        FocusService.instance?.reload()
    }

    private fun onPlayClicked() {
        val svc = FocusService.instance
        if (svc != null) {
            startService(Intent(this, FocusService::class.java).setAction(FocusService.ACTION_STOP))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            return
        }
        startPlayback()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == 1) {
            if (res.isEmpty() || res[0] != PackageManager.PERMISSION_GRANTED)
                Toast.makeText(this, "Sin permiso de notificaciones no podrás controlar el volumen desde la barra.", Toast.LENGTH_LONG).show()
            startPlayback()
        }
    }

    private fun startPlayback() {
        startForegroundService(Intent(this, FocusService::class.java).setAction(FocusService.ACTION_START))
    }

    // ---------- refresco ----------
    private fun refreshAll() {
        updating = true
        val modes = ToneEngine.Mode.values()

        presetViews.forEachIndexed { i, v ->
            v.background = if (i == cfg.preset) bg(CARD_SEL, 14, ACCENT) else bg(CARD, 14)
        }
        modeViews.forEachIndexed { i, v -> styleChip(v, i == cfg.mode) }
        noiseViews.forEachIndexed { i, v -> styleChip(v, i == cfg.noise) }
        timerViews.forEachIndexed { i, v -> styleChip(v, timerValues[i] == cfg.timerMin) }

        modeHint.text = when (modes[cfg.mode.coerceIn(0, modes.size - 1)]) {
            ToneEngine.Mode.BINAURAL -> "Necesita audífonos: cada oído recibe un tono distinto y el cerebro percibe la diferencia."
            ToneEngine.Mode.ISOCHRONIC -> "Pulsos de volumen a la frecuencia elegida. Sirve con parlante o audífonos."
            ToneEngine.Mode.MONAURAL -> "Los dos tonos se mezclan antes de llegar al oído. Sirve con parlante."
            ToneEngine.Mode.NOISE_ONLY -> "Solo ruido de fondo, sin tono. Elige el tipo abajo."
        }

        volSeek.progress = cfg.volume
        volTv.text = "${cfg.volume}%"
        beatSeek.progress = ((cfg.beat - 1f) / 0.5f).toInt().coerceIn(0, 118)
        beatTv.text = "${fmt(cfg.beat)} Hz"
        carSeek.progress = ((cfg.carrier - 100f) / 5f).toInt().coerceIn(0, 80)
        carTv.text = "${cfg.carrier.toInt()} Hz"
        noiseSeek.progress = cfg.noiseLevel
        noiseTv.text = "${cfg.noiseLevel}%"
        val toneOff = cfg.mode == ToneEngine.Mode.NOISE_ONLY.ordinal
        beatSeek.isEnabled = !toneOff
        carSeek.isEnabled = !toneOff
        beatSeek.alpha = if (toneOff) 0.35f else 1f
        carSeek.alpha = if (toneOff) 0.35f else 1f
        updating = false
        refreshState()
    }

    private fun refreshState() {
        val svc = FocusService.instance
        val running = svc != null
        playBtn.text = if (running) "■  Apagar" else "▶  Iniciar"
        playBtn.background = bg(if (running) DANGER else ACCENT, 16)
        statusTv.text = when {
            !running -> "Apagado"
            svc!!.playing -> "Sonando de fondo · puedes cerrar la app"
            else -> "En pausa (reanuda desde la notificación)"
        }
        timerTv.text = if (running && svc!!.endAt > 0) {
            val left = ((svc.endAt - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)
            "Se apaga en %d:%02d".format(left / 60, left % 60)
        } else if (cfg.timerMin > 0) "Se apagará ${cfg.timerMin} min después de iniciar" else "Sin temporizador"
    }

    private fun fmt(f: Float) = if (f % 1f == 0f) f.toInt().toString() else "%.1f".format(f)
}
