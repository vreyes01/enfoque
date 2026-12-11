import SwiftUI

private let bgColor = Color(red: 0.055, green: 0.067, blue: 0.086)
private let cardColor = Color(red: 0.094, green: 0.110, blue: 0.141)
private let cardSel = Color(red: 0.090, green: 0.227, blue: 0.200)
private let accent = Color(red: 0.302, green: 0.878, blue: 0.710)
private let sub = Color(red: 0.545, green: 0.592, blue: 0.659)
private let danger = Color(red: 1.0, green: 0.42, blue: 0.42)

struct ContentView: View {
    @StateObject private var p = Player()

    private let timerValues = [0, 15, 30, 60, 90]
    private let timerLabels = ["No", "15 min", "30 min", "1 h", "90 min"]

    var body: some View {
        ZStack {
            bgColor.ignoresSafeArea()
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Enfoque").font(.system(size: 32, weight: .bold))
                    Text("Frecuencias para concentrarte. Suenan de fondo mientras escuchas tu música o usas otras apps.")
                        .font(.subheadline).foregroundColor(sub)

                    playButton.padding(.top, 14)
                    Text(statusText).font(.footnote).foregroundColor(sub).frame(maxWidth: .infinity)

                    header("Volumen de las ondas")
                    sliderRow("Volumen", value: Binding(get: { p.volume }, set: { p.volume = $0 }),
                              range: 0...100, step: 1, label: "\(Int(p.volume))%")
                    note("Solo cambia estas ondas; el volumen de tu música no se toca.")

                    header("Para qué lo necesitas")
                    ForEach(0..<allPresets.count, id: \.self) { i in
                        Button { p.selectPreset(i) } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(allPresets[i].name).font(.system(size: 15, weight: .bold)).foregroundColor(.white)
                                Text(allPresets[i].desc).font(.system(size: 12.5)).foregroundColor(sub)
                                    .multilineTextAlignment(.leading)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(14)
                            .background(RoundedRectangle(cornerRadius: 14).fill(p.preset == i ? cardSel : cardColor))
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(p.preset == i ? accent : .clear, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }

                    header("Tipo de onda")
                    chips(["Binaural", "Isocrónico", "Monoaural", "Solo ruido"], selected: p.mode.rawValue) { i in
                        p.preset = -1
                        p.mode = WaveMode(rawValue: i) ?? .binaural
                        if p.mode == .noiseOnly && p.noise == .none {
                            p.noise = .brown
                            p.noiseLevel = 70
                        }
                    }
                    note(modeHint)

                    header("Ajuste fino")
                    sliderRow("Frecuencia objetivo", value: Binding(get: { p.beat }, set: { p.preset = -1; p.beat = $0 }),
                              range: 1...60, step: 0.5, label: "\(fmt(p.beat)) Hz")
                        .disabled(p.mode == .noiseOnly).opacity(p.mode == .noiseOnly ? 0.35 : 1)
                    sliderRow("Tono base (portadora)", value: Binding(get: { p.carrier }, set: { p.preset = -1; p.carrier = $0 }),
                              range: 100...500, step: 5, label: "\(Int(p.carrier)) Hz")
                        .disabled(p.mode == .noiseOnly).opacity(p.mode == .noiseOnly ? 0.35 : 1)

                    header("Ruido de fondo")
                    chips(["Ninguno", "Marrón", "Rosa", "Blanco"], selected: p.noise.rawValue) { i in
                        p.preset = -1
                        p.noise = NoiseType(rawValue: i) ?? .none
                        if p.noise != .none && p.noiseLevel == 0 { p.noiseLevel = 40 }
                    }
                    sliderRow("Nivel del ruido", value: Binding(get: { p.noiseLevel }, set: { p.preset = -1; p.noiseLevel = $0 }),
                              range: 0...100, step: 1, label: "\(Int(p.noiseLevel))%")

                    header("Apagar automáticamente")
                    chips(timerLabels, selected: timerValues.firstIndex(of: p.timerMin) ?? 0) { i in
                        p.timerMin = timerValues[i]
                    }
                    timerNote

                    header("Controles en pantalla de bloqueo")
                    Toggle(isOn: $p.lockControls) {
                        Text("Mostrar controles al bloquear (pausa tu música)").font(.system(size: 14))
                    }
                    .tint(accent)
                    note(p.lockControls
                         ? "Activado: aparecen Play/Pausa y ⏮ ⏭ (bajar/subir volumen) en la pantalla de bloqueo, pero iOS pausará tu música mientras suenan las ondas."
                         : "Desactivado: las ondas se mezclan con tu música. iOS no muestra controles en la pantalla de bloqueo en este modo; usa la app para ajustarlas.")

                    Text("Los efectos varían de persona a persona y la evidencia científica es todavía limitada: pruébalo y quédate con lo que te funcione. Si tienes epilepsia u otra condición neurológica, consulta antes con tu médico. Mantén el volumen bajo.")
                        .font(.system(size: 11.5)).foregroundColor(sub).padding(.top, 24)
                }
                .padding(20)
            }
        }
        .preferredColorScheme(.dark)
    }

    // MARK: piezas

    private var playButton: some View {
        Button {
            if p.running { p.stopAll() } else { p.start() }
        } label: {
            Text(p.running ? "■  Apagar" : "▶  Iniciar")
                .font(.system(size: 18, weight: .bold))
                .foregroundColor(bgColor)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 18)
                .background(RoundedRectangle(cornerRadius: 16).fill(p.running ? danger : accent))
        }
    }

    private var statusText: String {
        if !p.running { return "Apagado" }
        return p.playing ? "Sonando de fondo · puedes cerrar la app" : "En pausa"
    }

    private var modeHint: String {
        switch p.mode {
        case .binaural: return "Necesita audífonos: cada oído recibe un tono distinto y el cerebro percibe la diferencia."
        case .isochronic: return "Pulsos de volumen a la frecuencia elegida. Sirve con parlante o audífonos."
        case .monaural: return "Los dos tonos se mezclan antes de llegar al oído. Sirve con parlante."
        case .noiseOnly: return "Solo ruido de fondo, sin tono. Elige el tipo abajo."
        }
    }

    @ViewBuilder private var timerNote: some View {
        if p.running, let end = p.endDate {
            TimelineView(.periodic(from: .now, by: 1)) { _ in
                let left = max(0, Int(end.timeIntervalSinceNow))
                note(String(format: "Se apaga en %d:%02d", left / 60, left % 60))
            }
        } else if p.timerMin > 0 {
            note("Se apagará \(p.timerMin) min después de iniciar")
        } else {
            note("Sin temporizador")
        }
    }

    private func header(_ t: String) -> some View {
        Text(t.uppercased()).font(.system(size: 12, weight: .bold)).foregroundColor(sub)
            .kerning(1.2).padding(.top, 22)
    }

    private func note(_ t: String) -> some View {
        Text(t).font(.system(size: 12.5)).foregroundColor(sub).fixedSize(horizontal: false, vertical: true)
    }

    private func sliderRow(_ title: String, value: Binding<Double>, range: ClosedRange<Double>,
                           step: Double, label: String) -> some View {
        VStack(spacing: 2) {
            HStack {
                Text(title).font(.system(size: 14))
                Spacer()
                Text(label).font(.system(size: 14, weight: .bold)).foregroundColor(accent)
            }
            Slider(value: value, in: range, step: step).tint(accent)
        }
    }

    private func chips(_ labels: [String], selected: Int, action: @escaping (Int) -> Void) -> some View {
        HStack(spacing: 6) {
            ForEach(0..<labels.count, id: \.self) { i in
                Button { action(i) } label: {
                    Text(labels[i]).font(.system(size: 13, weight: .bold))
                        .foregroundColor(i == selected ? accent : .white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 11)
                        .background(RoundedRectangle(cornerRadius: 12).fill(i == selected ? cardSel : cardColor))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(i == selected ? accent : .clear, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func fmt(_ f: Double) -> String {
        f.truncatingRemainder(dividingBy: 1) == 0 ? String(Int(f)) : String(format: "%.1f", f)
    }
}
