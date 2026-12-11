# Enfoque (PWA)

Versión web instalable de Enfoque: tonos binaurales, isocrónicos, monoaurales y ruido de fondo para concentración e hiperfoco. Funciona en iPhone, Android y PC desde el navegador; no necesita tienda ni firma.

- `pwa/` — la app (HTML + JS, sin dependencias). `worklet.js` es el motor de audio (AudioWorklet).
- Cada push a esta rama publica `pwa/` en la rama `gh-pages` (GitHub Pages: Settings → Pages → Branch `gh-pages` / root).
- Para probarla en local: `cd pwa && python3 -m http.server 8000` y abrir http://localhost:8000

Los efectos de estas frecuencias varían entre personas y la evidencia es limitada.
