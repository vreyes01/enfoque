import AVFoundation
import MediaPlayer
import SwiftUI

struct Preset {
    let name: String
    let desc: String
    let mode: WaveMode
    let beat: Double
    let carrier: Double
    var noise: NoiseType = .none
    var noiseLevel: Double = 0
}

let allPresets: [Preset] = [
    Preset(name: "Hiperfoco · Gamma 40 Hz", desc: "Máxima activación. Pulsos isocrónicos, sirven con parlante.", mode: .isochronic, beat: 40, carrier: 250),
    Preset(name: "Foco profundo · Beta 18 Hz", desc: "Trabajo analítico, programar, resolver problemas.", mode: .binaural, beat: 18, carrier: 200),
    Preset(name: "Atención sostenida · 14 Hz", desc: "Concentración estable sin tensión (zona SMR).", mode: .binaural, beat: 14, carrier: 200),
    Preset(name: "Estudio · Alfa 10 Hz", desc: "Lectura y aprendizaje en calma.", mode: .binaural, beat: 10, carrier: 180),
    Preset(name: "Creatividad · Theta 6 Hz", desc: "Ideas, escritura, lluvia de ideas.", mode: .binaural, beat: 6, carrier: 150),
    Preset(name: "Calma · Alfa 8 Hz", desc: "Bajar el estrés antes de empezar.", mode: .binaural, beat: 8, carrier: 150),
    Preset(name: "Ruido marrón · Bloqueo", desc: "Solo ruido grave para tapar distracciones.", mode: .noiseOnly, beat: 10, carrier: 200, noise: .brown, noiseLevel: 70),
    Preset(name: "Sueño · Delta 2 Hz", desc: "Para dormirte (usa el temporizador).", mode: .binaural, beat: 2, carrier: 120),
]

final class Player: ObservableObject {
    private let d = UserDefaults.standard
    private let engine = ToneEngine()
    private var timer: Timer?
    private var stopWork: DispatchWorkItem?

    @Published var preset: Int { didSet { save() } }
    @Published var mode: WaveMode { didSet { apply(); save() } }
    @Published var beat: Double { didSet { apply(); save() } }
    @Published var carrier: Double { didSet { apply(); save() } }
    @Published var noise: NoiseType { didSet { apply(); save() } }
    @Published var noiseLevel: Double { didSet { apply(); save() } }
    @Published var volume: Double { didSet { apply(); save() } }
    @Published var timerMin: Int { didSet { schedule(); save() } }
    /// true = pantalla de bloqueo con controles, pero pausa tu música. false = se mezcla con tu música.
    @Published var lockControls: Bool { didSet { configureSession(); save() } }

    @Published var running = false
    @Published var playing = false
    @Published var endDate: Date?

    init() {
        preset = d.object(forKey: "preset") as? Int ?? 1
        mode = WaveMode(rawValue: d.object(forKey: "mode") as? Int ?? 0) ?? .binaural
        beat = d.object(forKey: "beat") as? Double ?? 18
        carrier = d.object(forKey: "carrier") as? Double ?? 200
        noise = NoiseType(rawValue: d.object(forKey: "noise") as? Int ?? 0) ?? .none
        noiseLevel = d.object(forKey: "noiseLevel") as? Double ?? 0
        volume = d.object(forKey: "volume") as? Double ?? 35
        timerMin = d.object(forKey: "timerMin") as? Int ?? 0
        lockControls = d.object(forKey: "lockControls") as? Bool ?? false
        apply()

        let nc = NotificationCenter.default
        nc.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] n in
            guard let self = self, self.running,
                  let v = n.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  let t = AVAudioSession.InterruptionType(rawValue: v) else { return }
            if t == .began {
                self.setPlaying(false)
            } else if let o = n.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt,
                      AVAudioSession.InterruptionOptions(rawValue: o).contains(.shouldResume) {
                try? AVAudioSession.sharedInstance().setActive(true)
                self.setPlaying(true)
            }
        }
        nc.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] n in
            // Se desconectaron los audífonos: pausa el binaural
            guard let self = self, self.playing, self.mode == .binaural,
                  let v = n.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
                  AVAudioSession.RouteChangeReason(rawValue: v) == .oldDeviceUnavailable else { return }
            self.setPlaying(false)
        }
    }

    private func save() {
        d.set(preset, forKey: "preset")
        d.set(mode.rawValue, forKey: "mode")
        d.set(beat, forKey: "beat")
        d.set(carrier, forKey: "carrier")
        d.set(noise.rawValue, forKey: "noise")
        d.set(noiseLevel, forKey: "noiseLevel")
        d.set(volume, forKey: "volume")
        d.set(timerMin, forKey: "timerMin")
        d.set(lockControls, forKey: "lockControls")
    }

    private func apply() {
        engine.mode = mode
        engine.beat = beat
        engine.carrier = carrier
        engine.noise = noise
        engine.noiseLevel = noiseLevel / 100
        engine.volume = volume / 100
        if running { updateNowPlaying() }
    }

    func selectPreset(_ i: Int) {
        let p = allPresets[i]
        mode = p.mode
        beat = p.beat
        carrier = p.carrier
        noise = p.noise
        noiseLevel = p.noiseLevel
        preset = i
    }

    var title: String { preset >= 0 ? allPresets[preset].name : "Frecuencia personalizada" }

    // MARK: reproducción

    private func configureSession() {
        let s = AVAudioSession.sharedInstance()
        try? s.setCategory(.playback, mode: .default, options: lockControls ? [] : [.mixWithOthers])
        try? s.setActive(true)
    }

    func start() {
        stopWork?.cancel()
        configureSession()
        do { try engine.start() } catch { return }
        running = true
        setupRemote()
        setPlaying(true)
        schedule()
    }

    func stopAll() {
        timer?.invalidate(); timer = nil
        endDate = nil
        setPlaying(false)
        let w = DispatchWorkItem { [weak self] in
            guard let self = self else { return }
            self.engine.stop()
            self.running = false
            MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
        stopWork = w
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.7, execute: w)
    }

    func setPlaying(_ p: Bool) {
        playing = p
        engine.active = p
        updateNowPlaying()
    }

    func changeVolume(_ delta: Double) {
        volume = min(100, max(0, volume + delta))
    }

    private func schedule() {
        timer?.invalidate(); timer = nil
        guard running, timerMin > 0 else { endDate = nil; return }
        let secs = Double(timerMin) * 60
        endDate = Date().addingTimeInterval(secs)
        timer = Timer.scheduledTimer(withTimeInterval: secs, repeats: false) { [weak self] _ in
            self?.stopAll()
        }
    }

    // MARK: pantalla de bloqueo / Centro de control

    private var remoteReady = false

    private func setupRemote() {
        guard !remoteReady else { return }
        remoteReady = true
        let c = MPRemoteCommandCenter.shared()
        c.playCommand.addTarget { [weak self] _ in self?.setPlaying(true); return .success }
        c.pauseCommand.addTarget { [weak self] _ in self?.setPlaying(false); return .success }
        c.togglePlayPauseCommand.addTarget { [weak self] _ in
            guard let self = self else { return .commandFailed }
            self.setPlaying(!self.playing); return .success
        }
        // Siguiente / anterior = subir / bajar el volumen de las ondas
        c.nextTrackCommand.addTarget { [weak self] _ in self?.changeVolume(10); return .success }
        c.previousTrackCommand.addTarget { [weak self] _ in self?.changeVolume(-10); return .success }
    }

    private func updateNowPlaying() {
        guard running else { return }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = [
            MPMediaItemPropertyTitle: title,
            MPMediaItemPropertyArtist: "Enfoque · Vol \(Int(volume))%",
            MPNowPlayingInfoPropertyPlaybackRate: playing ? 1.0 : 0.0,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: 0,
        ]
    }
}
