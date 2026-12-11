(() => {
'use strict';

const $ = (s, el = document) => el.querySelector(s);
const ua = navigator.userAgent;
const isIOS = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
const standalone = (window.matchMedia && window.matchMedia('(display-mode: standalone)').matches) || navigator.standalone === true;

// ---------- datos ----------
const PRESETS = [
  { n: 'Hiperfoco · Gamma 40 Hz', d: 'Máxima activación. Pulsos isocrónicos, sirven con parlante.', mode: 1, beat: 40, carrier: 250, noise: 0, nl: 0 },
  { n: 'Foco profundo · Beta 18 Hz', d: 'Trabajo analítico, programar, resolver problemas.', mode: 0, beat: 18, carrier: 200, noise: 0, nl: 0 },
  { n: 'Atención sostenida · 14 Hz', d: 'Concentración estable sin tensión (zona SMR).', mode: 0, beat: 14, carrier: 200, noise: 0, nl: 0 },
  { n: 'Estudio · Alfa 10 Hz', d: 'Lectura y aprendizaje en calma.', mode: 0, beat: 10, carrier: 180, noise: 0, nl: 0 },
  { n: 'Creatividad · Theta 6 Hz', d: 'Ideas, escritura, lluvia de ideas.', mode: 0, beat: 6, carrier: 150, noise: 0, nl: 0 },
  { n: 'Calma · Alfa 8 Hz', d: 'Bajar el estrés antes de empezar.', mode: 0, beat: 8, carrier: 150, noise: 0, nl: 0 },
  { n: 'Ruido marrón · Bloqueo', d: 'Solo ruido grave para tapar distracciones.', mode: 3, beat: 10, carrier: 200, noise: 1, nl: 70 },
  { n: 'Sueño · Delta 2 Hz', d: 'Para dormirte (usa el temporizador).', mode: 0, beat: 2, carrier: 120, noise: 0, nl: 0 },
];
const MODES = ['Binaural', 'Isocrónico', 'Monoaural', 'Solo ruido'];
const MODE_HINT = [
  'Necesita audífonos: cada oído recibe un tono distinto y el cerebro percibe la diferencia.',
  'Pulsos de volumen a la frecuencia elegida. Sirve con parlante o audífonos.',
  'Los dos tonos se mezclan antes de llegar al oído. Sirve con parlante.',
  'Solo ruido de fondo, sin tono. Elige el tipo abajo.',
];
const NOISES = ['Ninguno', 'Marrón', 'Rosa', 'Blanco'];
const TIMER_V = [0, 15, 30, 60, 90];
const TIMER_L = ['No', '15 min', '30 min', '1 h', '90 min'];
const ROUTES = [['bg', 'Segundo plano'], ['mix', 'Mezclar con mi música']];

// ---------- estado guardado ----------
const KEY = 'enfoque.v1';
const S = { preset: 1, mode: 0, beat: 18, carrier: 200, noise: 0, noiseLevel: 0, volume: 35, timerMin: 0, route: isIOS ? 'bg' : 'mix' };
try { Object.assign(S, JSON.parse(localStorage.getItem(KEY) || '{}')); } catch (e) {}
const save = () => { try { localStorage.setItem(KEY, JSON.stringify(S)); } catch (e) {} };

// ---------- helpers de DOM ----------
function h(tag, props, ...kids) {
  const e = document.createElement(tag);
  for (const k in (props || {})) {
    if (k === 'class') e.className = props[k];
    else if (k.startsWith('on')) e.addEventListener(k.slice(2), props[k]);
    else e.setAttribute(k, props[k]);
  }
  for (const c of kids.flat()) { if (c == null) continue; e.append(c.nodeType ? c : document.createTextNode(c)); }
  return e;
}
const fmt = (v) => (Number.isInteger(v) ? String(v) : v.toFixed(1));
let toastT;
function toast(msg) {
  const t = $('#toast'); t.textContent = msg; t.classList.add('show');
  clearTimeout(toastT); toastT = setTimeout(() => t.classList.remove('show'), 4500);
}

const updaters = [];
function slider(label, min, max, step, get, set, fmtv) {
  const out = h('b');
  const inp = h('input', { type: 'range', min, max, step });
  inp.addEventListener('input', () => { set(parseFloat(inp.value)); save(); post(); updateMS(); refresh(); });
  const el = h('div', null, h('div', { class: 'row' }, h('span', null, label), out), inp);
  updaters.push(() => { inp.value = get(); out.textContent = fmtv(get()); });
  return { el, inp };
}
function chips(labels, isSel, pick) {
  const btns = labels.map((l, i) => h('button', { class: 'chip', onclick: () => { pick(i); save(); post(); updateMS(); refresh(); } }, l));
  updaters.push(() => btns.forEach((b, i) => b.classList.toggle('sel', isSel(i))));
  return h('div', { class: 'chips' }, btns);
}

// ---------- interfaz ----------
const playBtn = h('button', { class: 'play', onclick: () => (running ? stopAll() : start()) });
const statusEl = h('p', { class: 'status' });
const installBox = h('div', { class: 'install' });
const modeHint = h('p', { class: 'note' });
const routeHint = h('p', { class: 'note' });
const timerNote = h('p', { class: 'note' });
let beatS, carS;

const presetCards = PRESETS.map((p, i) => h('button', { class: 'card', onclick: () => selectPreset(i) }, h('b', null, p.n), h('span', null, p.d)));

const app = $('#app');
app.append(
  h('h1', null, 'Enfoque'),
  h('p', { class: 'lead' }, 'Frecuencias para concentrarte. Suenan de fondo mientras usas otras apps.'),
  playBtn, statusEl, installBox,
  h('div', { class: 'sec' }, 'Volumen de las ondas'),
  slider('Volumen', 0, 100, 1, () => S.volume, (v) => (S.volume = v), (v) => v + '%').el,
  h('p', { class: 'note' }, 'Solo cambia estas ondas; el volumen de tu música no se toca.'),
  h('div', { class: 'sec' }, 'Para qué lo necesitas'),
  ...presetCards,
  h('div', { class: 'sec' }, 'Tipo de onda'),
  chips(MODES, (i) => S.mode === i, (i) => {
    S.preset = -1; S.mode = i;
    if (i === 3 && S.noise === 0) { S.noise = 1; S.noiseLevel = 70; }
  }),
  modeHint,
  h('div', { class: 'sec' }, 'Ajuste fino'),
  (beatS = slider('Frecuencia objetivo', 1, 60, 0.5, () => S.beat, (v) => { S.preset = -1; S.beat = v; }, (v) => fmt(v) + ' Hz')).el,
  (carS = slider('Tono base (portadora)', 100, 500, 5, () => S.carrier, (v) => { S.preset = -1; S.carrier = v; }, (v) => v + ' Hz')).el,
  h('div', { class: 'sec' }, 'Ruido de fondo'),
  chips(NOISES, (i) => S.noise === i, (i) => { S.preset = -1; S.noise = i; if (i && !S.noiseLevel) S.noiseLevel = 40; }),
  slider('Nivel del ruido', 0, 100, 1, () => S.noiseLevel, (v) => { S.preset = -1; S.noiseLevel = v; }, (v) => v + '%').el,
  h('div', { class: 'sec' }, 'Apagar automáticamente'),
  chips(TIMER_L, (i) => S.timerMin === TIMER_V[i], (i) => { S.timerMin = TIMER_V[i]; if (running) schedule(); }),
  timerNote,
  h('div', { class: 'sec' }, 'Modo de reproducción'),
  chips(ROUTES.map((r) => r[1]), (i) => S.route === ROUTES[i][0], (i) => { S.route = ROUTES[i][0]; route(); }),
  routeHint,
  h('p', { class: 'fine' }, 'Los efectos varían de persona a persona y la evidencia científica es todavía limitada: pruébalo y quédate con lo que te funcione. Si tienes epilepsia u otra condición neurológica, consulta antes con tu médico. Mantén el volumen bajo.')
);

function selectPreset(i) {
  const p = PRESETS[i];
  Object.assign(S, { preset: i, mode: p.mode, beat: p.beat, carrier: p.carrier, noise: p.noise, noiseLevel: p.nl });
  save(); post(); updateMS(); refresh();
}
const titleOf = () => (S.preset >= 0 ? PRESETS[S.preset].n : 'Frecuencia personalizada');

// ---------- instalación ----------
let deferredInstall = null;
window.addEventListener('beforeinstallprompt', (e) => { e.preventDefault(); deferredInstall = e; refresh(); });
window.addEventListener('appinstalled', () => { deferredInstall = null; refresh(); });
function renderInstall() {
  installBox.replaceChildren();
  if (standalone) { installBox.style.display = 'none'; return; }
  installBox.style.display = '';
  if (deferredInstall) {
    installBox.append('Instálala como app para abrirla desde tu pantalla de inicio.',
      h('br'), h('button', { onclick: async () => { deferredInstall.prompt(); try { await deferredInstall.userChoice; } catch (e) {} deferredInstall = null; refresh(); } }, 'Instalar app'));
  } else if (isIOS) {
    installBox.append('Para instalarla en iPhone: toca Compartir (el cuadro con la flecha) y luego «Añadir a pantalla de inicio».');
  } else {
    installBox.append('Para instalarla: menú del navegador → «Instalar app» o «Añadir a pantalla de inicio».');
  }
}

// ---------- motor de audio ----------
const audioEl = $('#out');
let ctx = null, node = null, dest = null;
let running = false, playing = false, busy = false, endAt = 0, gen = 0, idleT = 0, internal = 0;

const quiet = (fn) => { internal++; try { fn(); } finally { setTimeout(() => internal--, 600); } };

function post() {
  if (!node) return;
  node.port.postMessage({
    mode: S.mode, beat: S.beat, carrier: S.carrier, noise: S.noise,
    noiseLevel: S.noiseLevel / 100, volume: S.volume / 100, active: playing,
  });
}

function setSession() {
  // Safari: 'playback' = sigue con la pantalla bloqueada (pausa otras apps); 'ambient' = se mezcla.
  try { if (navigator.audioSession) navigator.audioSession.type = S.route === 'bg' ? 'playback' : 'ambient'; } catch (e) {}
}

function route() {
  save(); setSession();
  if (!node || !ctx) { refresh(); return; }
  try { node.disconnect(); } catch (e) {}
  if (S.route === 'bg') {
    node.connect(dest);
    if (audioEl.srcObject !== dest.stream) audioEl.srcObject = dest.stream;
    if (playing) quiet(() => audioEl.play().catch(() => {}));
  } else {
    node.connect(ctx.destination);
    quiet(() => { audioEl.pause(); audioEl.srcObject = null; });
  }
  updateMS(); refresh();
}

async function start() {
  const AC = window.AudioContext || window.webkitAudioContext;
  if (!AC || !window.AudioWorkletNode) { toast('Este navegador no soporta el audio necesario. Prueba con Chrome o Safari actualizados.'); return; }
  if (running || busy) return;
  busy = true;
  const my = ++gen;
  try {
    setSession();
    ctx = new AC({ latencyHint: 'playback' });
    dest = ctx.createMediaStreamDestination();
    // Todo esto debe ocurrir dentro del toque del usuario (iOS): por eso va antes del primer await.
    if (S.route === 'bg') { audioEl.srcObject = dest.stream; quiet(() => audioEl.play().catch(() => {})); }
    ctx.resume().catch(() => {});
    await ctx.audioWorklet.addModule('worklet.js');
    if (my !== gen) return;
    node = new AudioWorkletNode(ctx, 'focus', { numberOfInputs: 0, numberOfOutputs: 1, outputChannelCount: [2] });
    node.port.onmessage = (e) => { if (e.data && e.data.tick && endAt && Date.now() >= endAt) stopAll(); };
    ctx.onstatechange = refresh;
    running = true; playing = true;
    post(); route(); schedule(); setupMS();
  } catch (err) {
    console.error(err);
    toast('No se pudo iniciar el audio: ' + (err && err.message ? err.message : err));
    try { ctx && ctx.close(); } catch (e) {}
    ctx = null; node = null; running = false; playing = false;
  } finally { busy = false; refresh(); }
}

function setPlaying(p) {
  if (!running || !ctx) return;
  playing = p; post();
  clearTimeout(idleT);
  if (p) {
    ctx.resume().catch(() => {});
    if (S.route === 'bg') quiet(() => audioEl.play().catch(() => {}));
  } else {
    idleT = setTimeout(() => {          // tras el fade-out, dormir para ahorrar batería
      if (!playing && ctx) { ctx.suspend().catch(() => {}); if (S.route === 'bg') quiet(() => audioEl.pause()); }
    }, 700);
  }
  updateMS(); refresh();
}

function stopAll() {
  if (!running) return;
  const c = ctx, n = node, my = gen;
  playing = false; post(); clearTimeout(idleT);
  running = false; endAt = 0; ctx = null; node = null;
  setTimeout(() => {
    try { n.disconnect(); } catch (e) {}
    try { c.close(); } catch (e) {}
    if (my === gen) quiet(() => { audioEl.pause(); audioEl.srcObject = null; });
  }, 700);
  if ('mediaSession' in navigator) { try { navigator.mediaSession.playbackState = 'none'; navigator.mediaSession.metadata = null; } catch (e) {} }
  refresh();
}

function schedule() { endAt = S.timerMin > 0 ? Date.now() + S.timerMin * 60000 : 0; }

function vol(d) {
  S.volume = Math.min(100, Math.max(0, S.volume + d));
  save(); post(); updateMS(); refresh();
}

// Pausa/play desde el sistema (pantalla de bloqueo, audífonos) cuando suena por el reproductor
audioEl.addEventListener('pause', () => { if (!internal && running && playing && S.route === 'bg') setPlaying(false); });
audioEl.addEventListener('play', () => { if (!internal && running && !playing && S.route === 'bg') setPlaying(true); });

// ---------- pantalla de bloqueo / notificación ----------
function setupMS() {
  if (!('mediaSession' in navigator)) return;
  const set = (a, f) => { try { navigator.mediaSession.setActionHandler(a, f); } catch (e) {} };
  set('play', () => setPlaying(true));
  set('pause', () => setPlaying(false));
  set('stop', () => stopAll());
  set('previoustrack', () => vol(-10));   // ⏮ = bajar volumen de las ondas
  set('nexttrack', () => vol(10));        // ⏭ = subir volumen de las ondas
  updateMS();
}
function updateMS() {
  if (!running || !('mediaSession' in navigator) || typeof MediaMetadata === 'undefined') return;
  try {
    navigator.mediaSession.metadata = new MediaMetadata({
      title: titleOf(), artist: 'Enfoque · Vol ' + S.volume + '%', album: 'Frecuencias de concentración',
      artwork: [{ src: 'icon-512.png', sizes: '512x512', type: 'image/png' }],
    });
    navigator.mediaSession.playbackState = playing ? 'playing' : 'paused';
  } catch (e) {}
}

// ---------- refresco ----------
function refresh() {
  updaters.forEach((f) => f());
  presetCards.forEach((c, i) => c.classList.toggle('sel', S.preset === i));
  modeHint.textContent = MODE_HINT[S.mode];
  const noTone = S.mode === 3;
  beatS.inp.disabled = carS.inp.disabled = noTone;
  playBtn.textContent = running ? '■  Apagar' : '▶  Iniciar';
  playBtn.classList.toggle('on', running);
  statusEl.textContent = !running ? 'Apagado'
    : playing ? (ctx && ctx.state === 'running' ? 'Sonando de fondo · puedes cambiar de app' : 'Sonando… (toca Iniciar de nuevo si no oyes nada)')
    : 'En pausa';
  routeHint.textContent = S.route === 'bg'
    ? 'Segundo plano máximo: sigue sonando con la pantalla bloqueada y muestra controles en la pantalla de bloqueo o la notificación (⏮ ⏭ = bajar/subir volumen). Puede pausar tu música.'
    : 'Mezclar: intenta sonar junto a tu música. En iPhone suele cortarse al bloquear la pantalla; en Android depende del navegador y no muestra controles de volumen.';
  refreshTimer();
  renderInstall();
}
function refreshTimer() {
  if (running && endAt) {
    const left = Math.max(0, Math.round((endAt - Date.now()) / 1000));
    timerNote.textContent = 'Se apaga en ' + Math.floor(left / 60) + ':' + String(left % 60).padStart(2, '0');
    if (left === 0 && playing) stopAll();
  } else timerNote.textContent = S.timerMin > 0 ? 'Se apagará ' + S.timerMin + ' min después de iniciar' : 'Sin temporizador';
}
setInterval(refreshTimer, 1000);

refresh();
if ('serviceWorker' in navigator) window.addEventListener('load', () => navigator.serviceWorker.register('sw.js').catch(() => {}));
})();
