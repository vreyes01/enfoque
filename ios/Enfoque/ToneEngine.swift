import AVFoundation
import Foundation

enum WaveMode: Int, CaseIterable { case binaural, isochronic, monaural, noiseOnly }
enum NoiseType: Int, CaseIterable { case none, brown, pink, white }

private struct NoiseGen {
    var s: UInt32
    var brown = 0.0
    var b0 = 0.0, b1 = 0.0, b2 = 0.0, b3 = 0.0, b4 = 0.0, b5 = 0.0, b6 = 0.0

    init(seed: UInt32) { s = seed }

    mutating func white() -> Double {
        s ^= s << 13
        s ^= s >> 17
        s ^= s << 5
        return Double(Int32(bitPattern: s)) / 2147483648.0
    }

    mutating func next(_ t: NoiseType) -> Double {
        let w = white()
        switch t {
        case .none:
            return 0
        case .white:
            return w * 0.5
        case .brown:
            brown = (brown + 0.02 * w) / 1.02
            return brown * 3.5
        case .pink:
            b0 = 0.99886 * b0 + w * 0.0555179
            b1 = 0.99332 * b1 + w * 0.0750759
            b2 = 0.96900 * b2 + w * 0.1538520
            b3 = 0.86650 * b3 + w * 0.3104856
            b4 = 0.55000 * b4 + w * 0.5329522
            b5 = -0.7616 * b5 - w * 0.0168980
            let p = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362) * 0.11
            b6 = w * 0.115926
            return p
        }
    }
}

/// Generador de audio en tiempo real: binaural, isocrónico, monoaural y ruido.
final class ToneEngine {
    var mode: WaveMode = .binaural
    var beat: Double = 18
    var carrier: Double = 200
    var noise: NoiseType = .none
    var noiseLevel: Double = 0      // 0...1
    var volume: Double = 0.35       // 0...1
    var active = false              // true = suena (fade-in), false = silencio (fade-out)

    private let engine = AVAudioEngine()
    private var source: AVAudioSourceNode?
    private var sampleRate = 44100.0
    private var gain = 0.0
    private var pL = 0.0, pR = 0.0, pC = 0.0, pB = 0.0
    private var nL = NoiseGen(seed: 0x1234567)
    private var nR = NoiseGen(seed: 0x7654321)

    private func build() {
        let sr = engine.outputNode.outputFormat(forBus: 0).sampleRate
        sampleRate = sr > 0 ? sr : 44100
        let format = AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 2)!
        let node = AVAudioSourceNode(format: format) { [unowned self] _, _, frameCount, audioBufferList -> OSStatus in
            self.render(frameCount: Int(frameCount), list: audioBufferList)
            return noErr
        }
        engine.attach(node)
        engine.connect(node, to: engine.mainMixerNode, format: format)
        source = node
    }

    func start() throws {
        if source == nil { build() }
        if !engine.isRunning { try engine.start() }
    }

    func stop() {
        engine.stop()
    }

    private func render(frameCount: Int, list: UnsafeMutablePointer<AudioBufferList>) {
        let abl = UnsafeMutableAudioBufferListPointer(list)
        guard abl.count >= 2,
              let lp = abl[0].mData?.assumingMemoryBound(to: Float.self),
              let rp = abl[1].mData?.assumingMemoryBound(to: Float.self) else { return }

        let sr = sampleRate
        let twoPi = 2.0 * Double.pi
        let smooth = 1.0 - exp(-1.0 / (sr * 0.30))
        let m = mode
        let b = beat
        let fc = carrier
        let nType = noise
        let nLevel = noiseLevel * 0.8
        let vol = volume
        let target = active ? vol * vol : 0.0

        var incL = fc / sr
        var incR = fc / sr
        if m == .binaural || m == .monaural {
            incL = (fc - b / 2) / sr
            incR = (fc + b / 2) / sr
        }
        let incC = fc / sr
        let incB = b / sr

        for i in 0..<frameCount {
            gain += (target - gain) * smooth

            var l = 0.0
            var r = 0.0
            switch m {
            case .binaural:
                l = sin(twoPi * pL) * 0.5
                r = sin(twoPi * pR) * 0.5
            case .monaural:
                let s = (sin(twoPi * pL) + sin(twoPi * pR)) * 0.25
                l = s; r = s
            case .isochronic:
                let raw = min(max((sin(twoPi * pB) + 0.35) / 0.7, 0.0), 1.0)
                let gate = raw * raw * (3 - 2 * raw)
                let s = sin(twoPi * pC) * 0.5 * gate
                l = s; r = s
            case .noiseOnly:
                break
            }
            if nType != .none {
                l += nL.next(nType) * nLevel
                r += nR.next(nType) * nLevel
            }

            lp[i] = Float(tanh(l) * gain)
            rp[i] = Float(tanh(r) * gain)

            pL += incL; if pL >= 1 { pL -= 1 }
            pR += incR; if pR >= 1 { pR -= 1 }
            pC += incC; if pC >= 1 { pC -= 1 }
            pB += incB; if pB >= 1 { pB -= 1 }
        }
    }
}
