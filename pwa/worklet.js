// Motor de audio de Enfoque (AudioWorklet): binaural, isocrónico, monoaural y ruido.
// Se carga con audioWorklet.addModule('worklet.js'). Parámetros por port.postMessage.

class NoiseGen {
  constructor(seed) {
    this.s = seed | 0;
    this.brown = 0;
    this.b0 = 0; this.b1 = 0; this.b2 = 0; this.b3 = 0; this.b4 = 0; this.b5 = 0; this.b6 = 0;
  }
  white() {
    let s = this.s;
    s ^= s << 13; s ^= s >>> 17; s ^= s << 5;
    this.s = s;
    return (s | 0) / 2147483648;
  }
  next(type) {
    const w = this.white();
    switch (type) {
      case 3: return w * 0.5;                              // blanco
      case 1:                                              // marrón
        this.brown = (this.brown + 0.02 * w) / 1.02;
        return this.brown * 3.5;
      case 2: {                                            // rosa
        this.b0 = 0.99886 * this.b0 + w * 0.0555179;
        this.b1 = 0.99332 * this.b1 + w * 0.0750759;
        this.b2 = 0.96900 * this.b2 + w * 0.1538520;
        this.b3 = 0.86650 * this.b3 + w * 0.3104856;
        this.b4 = 0.55000 * this.b4 + w * 0.5329522;
        this.b5 = -0.7616 * this.b5 - w * 0.0168980;
        const p = (this.b0 + this.b1 + this.b2 + this.b3 + this.b4 + this.b5 + this.b6 + w * 0.5362) * 0.11;
        this.b6 = w * 0.115926;
        return p;
      }
      default: return 0;
    }
  }
}

class FocusProcessor extends AudioWorkletProcessor {
  constructor() {
    super();
    // mode: 0 binaural, 1 isocrónico, 2 monoaural, 3 solo ruido
    // noise: 0 ninguno, 1 marrón, 2 rosa, 3 blanco
    this.p = { mode: 0, beat: 18, carrier: 200, noise: 0, noiseLevel: 0, volume: 0.35, active: false };
    this.gain = 0;
    this.pL = 0; this.pR = 0; this.pC = 0; this.pB = 0;
    this.nL = new NoiseGen(0x1234567);
    this.nR = new NoiseGen(0x7654321);
    this.frames = 0;
    this.port.onmessage = (e) => Object.assign(this.p, e.data);
  }

  process(inputs, outputs) {
    const out = outputs[0];
    const L = out[0];
    const R = out[1] || out[0];
    const n = L.length;
    const sr = sampleRate;
    const TWO_PI = 2 * Math.PI;
    const smooth = 1 - Math.exp(-1 / (sr * 0.30));   // fade ≈ 0,3 s
    const { mode, beat, carrier: fc, noise, noiseLevel, volume, active } = this.p;
    const nLevel = noiseLevel * 0.8;
    const target = active ? volume * volume : 0;

    let incL = fc / sr, incR = fc / sr;
    if (mode === 0 || mode === 2) { incL = (fc - beat / 2) / sr; incR = (fc + beat / 2) / sr; }
    const incC = fc / sr;
    const incB = beat / sr;

    for (let i = 0; i < n; i++) {
      this.gain += (target - this.gain) * smooth;
      let l = 0, r = 0;
      if (mode === 0) {
        l = Math.sin(TWO_PI * this.pL) * 0.5;
        r = Math.sin(TWO_PI * this.pR) * 0.5;
      } else if (mode === 2) {
        l = r = (Math.sin(TWO_PI * this.pL) + Math.sin(TWO_PI * this.pR)) * 0.25;
      } else if (mode === 1) {
        let raw = (Math.sin(TWO_PI * this.pB) + 0.35) / 0.7;
        raw = raw < 0 ? 0 : raw > 1 ? 1 : raw;
        const gate = raw * raw * (3 - 2 * raw);        // pulso con rampas suaves
        l = r = Math.sin(TWO_PI * this.pC) * 0.5 * gate;
      }
      if (noise !== 0) {
        l += this.nL.next(noise) * nLevel;
        r += this.nR.next(noise) * nLevel;
      }
      L[i] = Math.tanh(l) * this.gain;
      R[i] = Math.tanh(r) * this.gain;

      this.pL += incL; if (this.pL >= 1) this.pL -= 1;
      this.pR += incR; if (this.pR >= 1) this.pR -= 1;
      this.pC += incC; if (this.pC >= 1) this.pC -= 1;
      this.pB += incB; if (this.pB >= 1) this.pB -= 1;
    }

    this.frames += n;
    if (this.frames >= sr) {            // latido de 1 s para el temporizador
      this.frames -= sr;
      this.port.postMessage({ tick: 1 });
    }
    return true;
  }
}

registerProcessor('focus', FocusProcessor);
